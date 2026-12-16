package com.rawr.camera.integration

import com.rawr.camera.architecture.CaptureScreenController
import com.rawr.camera.architecture.SetControlSurfaceStyle
import com.rawr.camera.architecture.SyncToneControls
import com.rawr.camera.model.CaptureMode
import com.rawr.camera.settings.model.*
import com.rawr.camera.video.VideoResolutionMode
import com.rawr.camera.video.toVideoImageSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch

/** Projects settings onto native preview and reports initial submission to its start gate. */
internal class CaptureSettingsSync(
    private val scope: CoroutineScope,
    private val values: Flow<SettingsValues>,
    private val latestSettings: () -> SettingsValues,
    private val previewCoordinator: RawPreviewCoordinator,
    private val controller: CaptureScreenController,
    /** The region the phone is in, for the mains frequency guess (re-read whenever the setting is applied). */
    private val mainsRegion: () -> String = { java.util.Locale.getDefault().country }
) {
    private val bindings = mutableListOf<suspend () -> Unit>()
    private var firstApplies = 0
    private var started = false

    /** While true the preview shows the look at its defaults; saved settings are never touched. */
    @Volatile private var comparing = false

    /**
     * Hold-to-compare: shows the preview with this look's own defaults (neutral tone, the AgX preset's values, the
     * film preset's look) while held, then puts the edited values back. Only the live preview changes.
     */
    fun setLookCompare(active: Boolean) {
        if (comparing == active) return
        comparing = active
        val settings = latestSettings()
        runCatching {
            // The look engine's look: "before" is the saved look the tweaks came from.
            if (settings.lookEngineEnabled) {
                val shown = if (active) settings.activeSavedLook()?.look?.let { settings.effectiveLookForMode(it) } else null
                (shown ?: settings.effectiveLookForMode()).let { previewCoordinator.setLook(it.toControls(), it.lookLutId.orEmpty()) }
            }
            if (active) {
                LiveTonemapState.values.value?.let { live ->
                    val contract = com.rawr.camera.model.TonemapControlContract
                    previewCoordinator.setTonemapParameters(live.copy(
                        renderExposure = 0f, blacks = contract.TONE_UI_NEUTRAL, shadows = contract.TONE_UI_NEUTRAL,
                        contrast = contract.TONE_UI_NEUTRAL, midtones = contract.TONE_UI_NEUTRAL,
                        highlights = contract.TONE_UI_NEUTRAL, whites = contract.TONE_UI_NEUTRAL,
                        saturation = contract.SATURATION_NEUTRAL, vibrance = contract.VIBRANCE_NEUTRAL
                    ))
                }
                if (settings.isAgxActive()) previewCoordinator.setAgxParameters(settings.activeAgxDefaults())
                if (settings.filmOn() && !settings.isVideo) {
                    val base = settings.selectedFilmPreset()?.look
                    if (base != null) previewCoordinator.setFilmSimLook(base.toFloatArray(), base.toIntArray())
                }
            } else {
                LiveTonemapState.values.value?.let { previewCoordinator.setTonemapParameters(it) }
                LiveTonemapState.agx.value?.let { previewCoordinator.setAgxParameters(it) }
                previewCoordinator.setFilmSimLook(settings.filmValues().toFloatArray(), settings.filmValues().toIntArray())
            }
        }
    }

    fun start() {
        check(!started)
        started = true
        // Diagnostics always record (bounded in native), so a bundle exported
        // after a problem already holds the evidence: no switch to remember.
        previewCoordinator.setPersistentDiagnosticsEnabled(true)
        previewCoordinator.setInternalTraceCaptureEnabled(true)
        syncSetting({ it.controlSurfaceStyle }) { controller.dispatch(SetControlSurfaceStyle(it)) }
        syncSetting({ it.oisEnabledPreference }) { previewCoordinator.setOisEnabled(it) }
        syncSetting({ it.lensProfiles }) { previewCoordinator.setLensProfiles(it) }
        // Start on the last used lens. Startup only: later values come from
        // the user's own switches, and replaying one could undo a newer switch.
        // Native falls back to the first lens if this one left the profile.
        syncStream(values.map { it.lastLensId }.take(1)) { id -> id?.let(previewCoordinator::selectLens) }
        syncSetting({ it.antiFlicker to it.rawrAe.enabled }) { (flicker, rawrAeOn) ->
            previewCoordinator.setAntibandingMode(
                com.rawr.camera.settings.model.antibandingModeFor(flicker, rawrAeOn, mainsRegion())
            )
        }
        syncSetting({ it.highlightProtection }) {
            previewCoordinator.setPostGainKneeWidthEv(com.rawr.camera.settings.model.postGainKneeWidthEvFor(it))
        }
        syncSetting({ if (it.isVideo) it.videoAutoKeyExposure else it.autoKeyExposure }) {
            previewCoordinator.setAutoKeyMode(it.nativeId)
        }
        // Photo local tone mapping; video always takes the adaptive curve.
        syncSetting({
            (if (!it.isVideo && it.photoToneMapping == PhotoToneMapping.Local) it.localToneShadowsEv else 0f) to it.localToneTuning
        }) { (shadows, tuning) -> previewCoordinator.setLocalTone(shadows, tuning) }
        // The next photo's merged frame count: the viewfinder's noise limit
        // on the local tone lift matches the still's.
        syncSetting({
            if (!it.isVideo && it.experimentalMultiframeEnabled)
                it.multiframeTuning.maxFrames.coerceIn(1, 30)
            else 1
        }) { previewCoordinator.setExpectedMergeFrames(it) }
        syncSetting({ it.maxPostGainId }) {
            previewCoordinator.setMaxAePostGain(com.rawr.camera.settings.model.maxPostGainForId(it))
        }
        syncSetting({ it.aePriorityDisabled }) { previewCoordinator.setAePriorityDisabled(it) }
        syncSetting({ it.faceDetectionEnabled }) { previewCoordinator.setFaceDetectionEnabled(it) }
        syncSetting({ it.rawrAe }) { previewCoordinator.setRawrAutoExposure(it) }
        syncSetting({ it.autoMinFpsId }) {
            previewCoordinator.setAutoMinFps(com.rawr.camera.settings.model.autoMinFpsForId(it))
        }
        syncSetting({ it.persistZslRingEnabled }) { previewCoordinator.setPersistZslRingEnabled(it) }
        // Rawr 17U fork: Video mode and fps reach the engine before the camera opens (this binding is part of the
        // initial-config gate). At 60 fps the 1x pads more sensor rows; sent later, the first viewfinder frames
        // were cropped for 30 fps and then jumped ~12% sideways (4K60 opening).
        syncSetting({ it.isVideo to com.rawr.camera.settings.model.videoFpsOrDefault(it.videoFps) }) { (video, fps) ->
            previewCoordinator.setVideoMode(video, fps)
        }
        syncSetting({ it.photoLensShadingEnabled }) { previewCoordinator.setLensShadingCorrectionEnabled(it) }
        // The viewfinder frames what the current mode saves.
        syncSetting({ if (it.isVideo) it.videoDistortionCorrectionEnabled else it.distortionCorrectionEnabled }) {
            previewCoordinator.setDistortionCorrectionEnabled(it)
        }
        // Idle video uses RawPreview until recording supplies the monitor
        // image. Match its recovery switch to the recorder, including when
        // entering/leaving Video; photo recovery can alter LOG highlights.
        syncSetting({ if (it.isVideo) it.videoHighlightEnabled else it.photoHighlightEnabled }) {
            previewCoordinator.setHighlightReconstructionEnabled(it)
        }
        syncSetting({ it.toVideoImageSettings() }) {
            previewCoordinator.setVideoImageSettings(it)
            // FCC and defringe are part of the prewarmed pipeline.
            prewarmVideo()
        }
        syncSetting({ it.effectiveVideoBitDepth() }) { prewarmVideo() }
        syncSetting({ it.experimentalZeroCopyEnabled }) { previewCoordinator.setExperimentalZeroCopy(it) }
        syncSetting({ it.experimentalMultiframeEnabled }) { previewCoordinator.setExperimentalMultiframeEnabled(it) }
        syncSetting({
            it.experimentalMultiframeEnabled && it.multiframeRextureBracket && it.rawrAe.enabled &&
                it.multiframeTuning.mergeAlgorithm == com.rawr.camera.settings.model.MultiframeMergeAlgorithm.Rexture
        }) { previewCoordinator.setRextureBracketEnabled(it) }
        syncSetting({ it.persistentEngineEnabled }) { previewCoordinator.setPersistentEngineEnabled(it) }
        // The look first, so enabling the engine builds it with the current look (native keeps it while off).
        syncSetting({ it.effectiveLookForMode().let { l -> l.toControls().toList() to l.lookLutId.orEmpty() } }) { (controls, id) ->
            previewCoordinator.setLook(controls.toFloatArray(), id)
        }
        syncSetting({ it.lookEngineEnabled }) { previewCoordinator.setLookEngineEnabled(it) }
        // Keyed on profile identity + LUT structure (tone normalized out):
        // native profile switches rebuild the tonemap engine, so tone-only
        // edits must not retrigger them (tone flows via setTonemapParameters).
        syncSetting({ it.renderProfileSyncKey() }) { (profile, id, _) ->
            previewCoordinator.setColorRenderProfile(profile, id)
        }
        // Film simulation is a photo look; the Video viewfinder must not apply it.
        syncSetting({ it.filmOn() && !it.isVideo }) { previewCoordinator.setFilmSim(it) }
        syncSetting({ it.viewfinderDivisor }) { previewCoordinator.setViewfinderDivisor(it) }
        syncSetting({ it.filmValues() }) { look ->
            if (!comparing) previewCoordinator.setFilmSimLook(look.toFloatArray(), look.toIntArray())
        }
        syncSetting({ it.peakingSensitivityId }) { id ->
            val sensitivity =
                when (id) {
                    "peaking.low" -> 0.25f
                    "peaking.high" -> 0.75f
                    else -> 0.50f
                }
            previewCoordinator.setFocusPeakingSensitivity(sensitivity)
        }
        syncStream(LiveTonemapState.values.filterNotNull()) { applyTonemapState(it) }
        syncStream(LiveTonemapState.agx.filterNotNull()) { if (!comparing) previewCoordinator.setAgxParameters(it) }
        firstApplies = bindings.size
        bindings.forEach { collect -> scope.launch { collect() } }
    }

    private fun <T> syncSetting(select: (SettingsValues) -> T, apply: suspend (T) -> Unit) {
        syncStream(values.map(select).distinctUntilChanged(), apply)
    }

    private fun <T> syncStream(source: Flow<T>, apply: suspend (T) -> Unit) {
        bindings += {
            var first = true
            source.collect { value ->
                apply(value)
                if (first) {
                    first = false
                    firstApplies--
                    if (firstApplies == 0) previewCoordinator.setInitialConfigReady()
                }
            }
        }
    }

    /**
     * Arms/clears the native idle-preview crop to the exact record window.
     * 16:9 outputs crop the open-gate preview to the centered record rect;
     * Open Gate and Photo show the full frame (clear). Output sizes are
     * sensor-landscape, matching the recorder's frame sizes.
     */
    /**
     * What the camera's flash runs: in photo the saved flash mode, in video the torch (0 off, 1 auto, 2 on, 3 torch).
     * Sent again on a lens or mode change; a lens without a flash ignores it.
     */
    fun updateFlash(state: com.rawr.camera.model.CaptureUiState) {
        val applied = if (state.captureMode == CaptureMode.Video) (if (state.videoTorch) 3 else 0) else state.flashMode.ordinal
        previewCoordinator.setFlashMode(applied)
    }

    fun updatePreviewCrop(mode: CaptureMode, resolution: VideoResolutionMode) {
        // The recorder's frame (VideoCropRequest); native resolves Open Gate and applies the
        // aspect with the same rule, for the viewfinder and the prewarm.
        val state = controller.state.value
        val photo = state.photoAspect
        val photoCrop = mode == CaptureMode.Photo && photo != com.rawr.camera.model.PhotoAspect.Native
        // Photo: the JPEG crop goes native at once; the viewfinder shows the same frame
        // (the image area at that aspect, as the video Open Gate crop does).
        previewCoordinator.setPhotoAspect(if (photoCrop) photo.num else 0, if (photoCrop) photo.den else 0)
        val request = when {
            photoCrop -> com.rawr.camera.video.VideoCropRequest(0, 0, photo.num, photo.den)
            mode != CaptureMode.Video -> null
            else -> com.rawr.camera.video.videoCropRequest(resolution, state.videoAspect)
        }
        if (request == null) previewCoordinator.clearVideoPreviewCrop()
        else previewCoordinator.setVideoPreviewCropOut(request.width, request.height, request.num, request.den)
        prewarmVideo(mode, resolution)
    }

    /** Builds (Video) or frees (Photo) the recording pipeline so recording starts at once. */
    fun prewarmVideo(
        mode: CaptureMode = controller.state.value.captureMode,
        resolution: VideoResolutionMode = controller.state.value.videoResolution
    ) {
        if (mode != CaptureMode.Video) {
            previewCoordinator.releaseVideoProcessing()
            return
        }
        val (width, height) = when (resolution) {
            VideoResolutionMode.HD1080 -> 1920 to 1080
            VideoResolutionMode.UHD4K -> 3840 to 2160
            VideoResolutionMode.OPEN_GATE -> 0 to 0
        }
        previewCoordinator.prewarmVideo(width, height, latestSettings().effectiveVideoBitDepth())
    }

    private fun applyTonemapState(tone: com.rawr.camera.model.ImageToneState) {
        runCatching {
            if (!comparing) previewCoordinator.setTonemapParameters(tone)
        }.onFailure {
            // A native hiccup must never cancel the LiveTonemapState collector,
            // or settings -> capture tone sync would die for the rest of the session.
        }
        controller.dispatch(SyncToneControls.fromImageTone(tone))
    }

}
