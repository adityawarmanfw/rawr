package com.rawr.camera

import android.Manifest
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.rawr.camera.architecture.TriggerCapture
import com.rawr.camera.integration.NativeCameraUiSnapshot
import com.rawr.camera.model.CaptureMode
import com.rawr.camera.settings.SettingsActivity
import com.rawr.camera.ui.CaptureRoute
import com.rawr.camera.ui.CaptureTheme
import com.rawr.camera.ui.controls.VideoControlState
import com.rawr.camera.video.AvSyncProbe
import com.rawr.camera.video.P010WriterProbe
import com.rawr.camera.video.VideoCapabilityProbe
import com.rawr.camera.video.VideoEncoderProbe
import com.rawr.camera.video.VideoResolutionMode
import com.rawr.camera.video.VideoVulkanProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

open class MainActivity : ComponentActivity() {
    private val captureViewModel by lazy { CaptureSession.viewModel(application) }

    /** True for [SecureCameraActivity], which may be on screen over the keyguard. */
    protected open val lockScreenCamera = false
    private var started = false
    private var startGeneration = 0L
    private var diagnosticCapturePending = false
    private var highlightReplayPending = false
    private var highlightReplayInputPath: String? = null
    private var diagnosticTargetCameraId: String? = null
    private var autoVideoSeconds = 0

    private val microphonePermissionLauncher: androidx.activity.result.ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            microphoneRecordingPermission.onResult(granted)
        }
    private val microphoneRecordingPermission: com.rawr.camera.video.MicrophoneRecordingPermission =
        com.rawr.camera.video.MicrophoneRecordingPermission(
        lifecycle,
        { checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED },
        { microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
        { ticket -> captureViewModel.recording.startAfterMicrophonePermission(ticket) }
    )

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && started) startPreviewAndMaybeDiagnosticCapture()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.rawr.camera.i18n.I18n.init(this)
        // Dev/test hooks: win over persisted settings via the startup override
        // (applied when the settings stream emits, so there is no race).
        captureViewModel.applyStartupVideoOverrides(
            resolution = if (intent.hasExtra("raw_video_mode")) {
                VideoResolutionMode.fromName(intent.getStringExtra("raw_video_mode"))
            } else {
                null
            },
            fps = if (intent.hasExtra("raw_video_fps")) {
                intent.getIntExtra("raw_video_fps", 30).takeIf { it == 24 || it == 30 }
            } else {
                null
            }
        )
        enableEdgeToEdge()
        if (intent.getBooleanExtra("video_capability_probe", false)) {
            lifecycleScope.launch {
                val report = withContext(Dispatchers.IO) { VideoCapabilityProbe.report().toString(2) }
                withContext(Dispatchers.IO) {
                    java.io.File(filesDir, "video_capabilities.json").writeText(report)
                }
                android.util.Log.i("RawrVideoProbe", "Wrote video_capabilities.json")
            }
        }
        if (intent.getBooleanExtra("video_encoder_probe", false)) {
            val report = runBlocking(Dispatchers.IO) { VideoEncoderProbe.run(filesDir).toString(2) }
            java.io.File(filesDir, "video_encoder_probe.json").writeText(report)
            android.util.Log.i("RawrVideoProbe", "Wrote video_encoder_probe.json")
        }
        if (intent.getBooleanExtra("p010_writer_probe", false)) {
            // The probe creates its own VulkanContext; finish it before the
            // preview starts, because Rawr's Vulkan loader dispatch is shared.
            val report = runBlocking(Dispatchers.IO) { P010WriterProbe.run().toString(2) }
            java.io.File(filesDir, "p010_writer_probe.json").writeText(report)
            android.util.Log.i("RawrVideoProbe", "Wrote p010_writer_probe.json")
        }
        if (intent.getBooleanExtra("video_vulkan_probe", false)) {
            val report = runBlocking(Dispatchers.IO) { VideoVulkanProbe.run(filesDir).toString(2) }
            java.io.File(filesDir, "video_vulkan_probe.json").writeText(report)
            android.util.Log.i("RawrVideoProbe", "Wrote video_vulkan_probe.json")
        }
        if (intent.getBooleanExtra("av_sync_probe", false)) {
            val report = runBlocking(Dispatchers.IO) { AvSyncProbe.run(filesDir).toString(2) }
            java.io.File(filesDir, "av_sync_probe.json").writeText(report)
            android.util.Log.i("RawrVideoProbe", "Wrote av_sync_probe.json")
        }
        intent.getStringExtra(EXTRA_CAMERA_ID)?.takeIf { id -> id.toIntOrNull()?.let { it in 0..63 } == true }?.let {
            diagnosticTargetCameraId = it
            captureViewModel.selectCameraIdFromIntent(it)
        }
        autoVideoSeconds = intent.getIntExtra("raw_video_seconds", 0).coerceIn(0, 600)
        val encoderOverrideNames = listOf(
            "raw_video_bitrate", "raw_video_intra_frames", "raw_video_bitrate_mode",
            "raw_video_max_b_frames", "raw_video_audio_channels", "raw_video_audio_bitrate", "raw_video_bit_depth",
            "raw_video_audio_pcm_bits"
        )
        captureViewModel.recordingOptions = com.rawr.camera.video.RecordingOptions(
            shutterNs = if (BuildConfig.DEBUG && intent.hasExtra("raw_video_test_shutter_ns"))
                intent.getLongExtra("raw_video_test_shutter_ns", 33_333_333L) else null,
            iso = if (BuildConfig.DEBUG && intent.hasExtra("raw_video_test_iso"))
                intent.getIntExtra("raw_video_test_iso", 1600) else null,
            encoderOverrides = if (BuildConfig.DEBUG) encoderOverrideNames.filter(intent::hasExtra)
                .associateWith { intent.getIntExtra(it, 0) } else emptyMap(),
            inspectOutput = autoVideoSeconds > 0
        )
        captureViewModel.previewCoordinator.setPreferredAccessRoute(intent.getStringExtra(EXTRA_CAMERA_ROUTE))
        captureViewModel.previewCoordinator.setPreferredColorMode(intent.getStringExtra(EXTRA_COLOR_MODE))
        val diagnosticMode =
            when (intent.getStringExtra(EXTRA_DIAGNOSTIC_MODE)?.lowercase()) {
                null, "", "camera" -> 0
                "checker", "screen_checker" -> 1
                "tone_pattern" -> 2
                "linear_pattern" -> 3
                "linear_actual" -> 4
                "uv", "uv_transform" -> 5
                else -> 0
            }
        captureViewModel.previewCoordinator.setPipelineDiagnostic(diagnosticMode)
        intent.getIntExtra(EXTRA_CPU_RAW_COPY_PROBE_FRAMES, 0).takeIf { it > 0 }?.let {
            captureViewModel.previewCoordinator.setCpuRawCopyProbeFrames(it.coerceAtMost(200))
        }
        diagnosticCapturePending = intent.getBooleanExtra(EXTRA_RAW_STILL_CAPTURE_ONCE, false)
        val replayRequestFile = java.io.File(filesDir, "highlight_replay_request.txt")
        val replayRequestPath =
            runCatching {
                replayRequestFile
                    .takeIf { it.isFile }
                    ?.readText()
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
            }.getOrNull()
        highlightReplayPending = intent.getBooleanExtra(EXTRA_HIGHLIGHT_REPLAY_ONCE, false) || replayRequestPath != null
        highlightReplayInputPath = intent.getStringExtra(EXTRA_HIGHLIGHT_REPLAY_INPUT)
            ?: replayRequestPath
            ?: java.io.File(filesDir, "highlight_replay_input.rgba16f").absolutePath
        if (highlightReplayPending) {
            val source = if (intent.getBooleanExtra(EXTRA_HIGHLIGHT_REPLAY_ONCE, false)) "intent" else "request_file"
            android.util.Log.i("RawrCamReplay", "HIGHLIGHT_REPLAY_STAGE intent_received source=$source")
        }
        setContent {
            val renderProfiles by captureViewModel.renderProfiles.collectAsStateWithLifecycle()
            val filmSimQuick by captureViewModel.filmSimQuick.collectAsStateWithLifecycle()
            val viewfinderQuick by captureViewModel.viewfinderQuick.collectAsStateWithLifecycle()
            val latestGalleryImage by captureViewModel.latestGalleryImage.collectAsStateWithLifecycle()
            val lockScreenShots by captureViewModel.lockScreenShots.newestFirst.collectAsStateWithLifecycle()
            val videoSelection = androidx.compose.runtime.remember(captureViewModel) {
                captureViewModel.controller.state.map { it.videoResolution to it.videoFps }.distinctUntilChanged()
            }
            val initialVideoSelection = androidx.compose.runtime.remember(captureViewModel) {
                captureViewModel.controller.state.value.let { it.videoResolution to it.videoFps }
            }
            val selectedVideo by videoSelection.collectAsStateWithLifecycle(initialVideoSelection)
            val recording by captureViewModel.recording.state.collectAsStateWithLifecycle()
            val videoAudioInput by captureViewModel.videoAudioInput.collectAsStateWithLifecycle()
            androidx.compose.runtime.LaunchedEffect(Unit) {
                captureViewModel.recording.errors.collect { message ->
                    Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
                }
            }
            CaptureTheme {
                CaptureRoute(
                    controller = captureViewModel.controller,
                    previewCoordinator = captureViewModel.previewCoordinator,
                    renderProfiles = renderProfiles,
                    onSelectRenderProfile = captureViewModel::selectRenderProfileFromCapture,
                    onOpenSettings = {
                        whenUnlocked { open(Intent(this@MainActivity, SettingsActivity::class.java)) }
                    },
                    onOpenFilmSimSettings = {
                        openSettings(com.rawr.camera.settings.model.SettingsSection.FilmSim)
                    },
                    // Not gated here: the Look controls ask for the unlock before they copy the look to edit.
                    onOpenRextone = {
                        open(
                            SettingsActivity.openIntent(
                                this@MainActivity,
                                com.rawr.camera.settings.model.SettingsSection.Rextone
                            )
                        )
                    },
                    onOpenLensSettings = { lensId ->
                        whenUnlocked { open(SettingsActivity.openLensIntent(this@MainActivity, lensId)) }
                    },
                    onOpenMultiframeSettings = {
                        openSettings(com.rawr.camera.settings.model.SettingsSection.Multiframe)
                    },
                    // The lock screen camera shows only what was shot in this session.
                    latestImageUri = if (lockScreenCamera) lockScreenShots.firstOrNull() else latestGalleryImage,
                    onOpenLatestImage = ::openGallery,
                    onOpenRenderer = {
                        whenUnlocked {
                            open(Intent(this@MainActivity, com.rawr.camera.renderer.RendererActivity::class.java))
                        }
                    },
                    unlockGate = if (lockScreenCamera) ::whenUnlocked else null,
                    filmQuick = filmSimQuick,
                    onFilmEvent = captureViewModel::onFilmEvent,
                    quick = viewfinderQuick,
                    onQuickEvent = captureViewModel::onQuickEvent,
                    videoControls = VideoControlState(
                        resolution = selectedVideo.first.label,
                        fps = selectedVideo.second,
                        recording = recording.recording,
                        busy = recording.busy,
                        status = recording.status,
                        timing = recording.timing,
                        audio = videoAudioInput
                    ),
                    onToggleVideoRecording = ::toggleVideoRecording
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        started = true
        // A viewfinder you are only looking at must not time out; onStop clears this.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        captureViewModel.onViewfinderStarted()
        if (!lockScreenCamera) SecureCameraActivity.closeLeftover()
        val generation = ++startGeneration
        lifecycleScope.launch {
            // On the lock screen the camera comes first: no redirect to the Renderer, and a running export carries on.
            if (!isLocked()) {
                val renderer = com.rawr.camera.renderer.RendererStore.get(this@MainActivity)
                renderer.awaitReady()
                if (!started || generation != startGeneration) return@launch
                if (renderer.busy.value || renderer.hasInterruptedExport()) {
                    open(Intent(this@MainActivity, com.rawr.camera.renderer.RendererActivity::class.java))
                    return@launch
                }
            }
            captureViewModel.refreshLatestGalleryImage()
            if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                startPreviewAndMaybeDiagnosticCapture()
            } else {
                // The system's permission dialog would open behind the lock screen. Posted: an unlock can only be
                // asked for once the viewfinder is visible.
                window.decorView.post { whenUnlocked { permissionLauncher.launch(Manifest.permission.CAMERA) } }
            }
        }
    }

    protected fun isLocked(): Boolean =
        lockScreenCamera && getSystemService(KeyguardManager::class.java).isKeyguardLocked

    /** Opens another screen. From the lock screen camera (unlocked by then) it goes on top of normal Rawr. */
    private fun open(intent: Intent) {
        if (!lockScreenCamera) return startActivity(intent)
        val viewfinder = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivities(arrayOf(viewfinder, intent))
    }

    /** Runs [action] now, or on the lock screen once the user has unlocked. A cancelled unlock runs nothing. */
    private fun whenUnlocked(action: () -> Unit) {
        if (!isLocked()) return action()
        getSystemService(KeyguardManager::class.java).requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = action()
            }
        )
    }

    private fun openSettings(section: com.rawr.camera.settings.model.SettingsSection) {
        whenUnlocked { open(SettingsActivity.openIntent(this, section)) }
    }

    private fun startPreviewAndMaybeDiagnosticCapture() {
        captureViewModel.startPreview()
        if (autoVideoSeconds > 0) {
            val seconds = autoVideoSeconds
            autoVideoSeconds = 0
            lifecycleScope.launch {
                var readyGeneration = 0L
                var readySamples = 0
                repeat(150) {
                    val snapshot = NativeCameraUiSnapshot.parse(
                        captureViewModel.previewCoordinator.cameraControlSnapshot())
                    if (snapshot != null && snapshot.appliedRawFps != null &&
                        snapshot.measuredViewfinderFps != null) {
                        readySamples = if (snapshot.generation == readyGeneration) readySamples + 1 else 1
                        readyGeneration = snapshot.generation
                    } else {
                        readySamples = 0
                    }
                    if (readySamples >= 3) {
                        captureViewModel.recording.start()?.join()
                        if (captureViewModel.recording.state.value.recording) {
                            delay(seconds * 1_000L)
                            captureViewModel.recording.stop()
                        }
                        return@launch
                    }
                    delay(100L)
                }
                android.util.Log.e("RawrVideo", "RAW stream not ready for auto recording")
            }
        }
        if (diagnosticCapturePending) {
            diagnosticCapturePending = false
            window.decorView.postDelayed({ captureViewModel.controller.dispatch(TriggerCapture) }, 750L)
        }
        if (highlightReplayPending) {
            highlightReplayPending = false
            lifecycleScope.launch {
                val input = highlightReplayInputPath
                if (input.isNullOrBlank()) return@launch
                // Consume the durable replay request only after the app has actually
                // entered replay handling. This makes cold-start delivery independent
                // of vendor intent-extra quirks while avoiding accidental replay on
                // ordinary subsequent launches.
                runCatching { java.io.File(filesDir, "highlight_replay_request.txt").delete() }
                repeat(200) {
                    val snapshot =
                        NativeCameraUiSnapshot.parse(
                            captureViewModel.previewCoordinator.cameraControlSnapshot()
                        )
                    if (snapshot != null &&
                        (diagnosticTargetCameraId == null || snapshot.cameraId == diagnosticTargetCameraId)
                    ) {
                        val result =
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                captureViewModel.previewCoordinator.runHighlightReplay(input)
                            }
                        android.util.Log.i("RawrCamReplay", result)
                        return@launch
                    }
                    delay(100L)
                }
                android.util.Log.e("RawrCamReplay", "HIGHLIGHT_REPLAY_FAIL camera_not_ready")
            }
        }
    }

    private fun openGallery() {
        if (isLocked() && reviewLockScreenShots()) return
        whenUnlocked { captureViewModel.latestGalleryImage.value?.let(::openGalleryImage) }
    }

    /**
     * This session's shots, over the keyguard, in a viewer that shows nothing else (Android's secure review). False
     * without any shot or such a viewer.
     */
    private fun reviewLockScreenShots(): Boolean {
        // Without those deleted in the gallery meanwhile.
        val shots = captureViewModel.lockScreenShots.newestFirst.value.filter { contentResolver.getType(it) != null }
        val first = shots.firstOrNull() ?: return false
        val intent = Intent(MediaStore.ACTION_REVIEW_SECURE)
            .setDataAndType(first, contentResolver.getType(first))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // Only the phone's own gallery gets the shots; a chooser would open behind the lock screen.
        val viewer = packageManager.queryIntentActivities(
            intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_SYSTEM_ONLY.toLong())
        ).firstOrNull()?.activityInfo ?: return false
        intent.setClassName(viewer.packageName, viewer.name)
        intent.clipData = ClipData.newUri(contentResolver, null, first).apply {
            shots.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        // Google Photos shows the other shots from this list instead of the clip data; other galleries ignore it.
        val mediaIds = shots.filter { it.authority == MediaStore.AUTHORITY }.map(ContentUris::parseId)
        if (mediaIds.isNotEmpty()) {
            intent.putExtra("com.google.android.apps.photos.api.secure_mode", true)
            intent.putExtra("com.google.android.apps.photos.api.secure_mode_ids", mediaIds.toLongArray())
        }
        startActivity(intent)
        return true
    }

    protected val lockScreenShots get() = captureViewModel.lockScreenShots

    private fun openGalleryImage(uri: Uri) {
        val intent =
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "image/jpeg")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        try {
            open(intent)
        } catch (_: ActivityNotFoundException) {
            // No compatible gallery/photo viewer is installed; keep the camera usable.
        }
    }

    override fun onResume() {
        super.onResume()
        // Opened as Android's camera (CameraIntentActivity): Photo, or Video for the video camera action.
        CameraIntentRequest.take()?.let { captureViewModel.controller.dispatch(com.rawr.camera.architecture.SetCaptureMode(it)) }
        captureViewModel.foreground.resume(this)
        captureViewModel.setUiPresentationActive(true)
    }

    override fun onUserLeaveHint() {
        captureViewModel.setUiPresentationActive(false)
        super.onUserLeaveHint()
    }

    override fun onPause() {
        captureViewModel.setUiPresentationActive(false)
        captureViewModel.foreground.pause(this)
        super.onPause()
    }

    override fun onStop() {
        captureViewModel.foreground.pause(this)
        started = false
        startGeneration++
        captureViewModel.onViewfinderStopped()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onStop()
    }

    // Volume down is a hardware shutter: photo capture, or start/stop in video.
    // Held-key repeats are dropped so one press is one shot, and the key is
    // consumed so the system volume panel never appears over the viewfinder.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return super.onKeyDown(keyCode, event)
        if (started && event.repeatCount == 0) triggerShutter()
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) true else super.onKeyUp(keyCode, event)

    private fun triggerShutter() {
        if (captureViewModel.controller.state.value.captureMode == CaptureMode.Video) {
            toggleVideoRecording()
        } else {
            captureViewModel.controller.dispatch(TriggerCapture)
        }
    }

    private fun toggleVideoRecording() {
        val state = captureViewModel.recording.state.value
        if (state.recording || captureViewModel.controller.state.value.selfTimerRemainingMs != null ||
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) {
            captureViewModel.recording.toggle()
        } else {
            whenUnlocked {
                captureViewModel.recording.permissionTicket()?.let(microphoneRecordingPermission::request)
            }
        }
    }

    private companion object {
        const val EXTRA_CAMERA_ID = "camera_id"
        const val EXTRA_CAMERA_ROUTE = "camera_route"
        const val EXTRA_DIAGNOSTIC_MODE = "diagnostic_mode"
        const val EXTRA_CPU_RAW_COPY_PROBE_FRAMES = "cpu_raw_copy_probe_frames"
        const val EXTRA_RAW_STILL_CAPTURE_ONCE = "raw_still_capture_once"
        const val EXTRA_COLOR_MODE = "color_mode"
        const val EXTRA_HIGHLIGHT_REPLAY_ONCE = "highlight_replay_once"
        const val EXTRA_HIGHLIGHT_REPLAY_INPUT = "highlight_replay_input"
    }
}
