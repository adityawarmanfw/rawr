package com.rawr.camera.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.rawr.camera.architecture.CaptureDispatch
import com.rawr.camera.architecture.CaptureFilmEvent
import com.rawr.camera.architecture.CaptureQuickEvent
import com.rawr.camera.architecture.CloseFocusSelector
import com.rawr.camera.architecture.CloseTopBarPanels
import com.rawr.camera.architecture.SelectLens
import com.rawr.camera.architecture.SetExposureMode
import com.rawr.camera.architecture.ToggleMonitorPanel
import com.rawr.camera.architecture.ToggleWhiteBalancePanel
import com.rawr.camera.model.CaptureControlLayout
import com.rawr.camera.model.ViewfinderQuickState
import com.rawr.camera.model.CaptureMode
import com.rawr.camera.model.CaptureUiState
import com.rawr.camera.model.ExposureMode
import com.rawr.camera.model.FilmSimQuickState
import com.rawr.camera.model.RenderProfileQuickState
import com.rawr.camera.model.physicalLensGroups
import com.rawr.camera.video.VideoResolutionMode
import kotlin.math.roundToInt

private enum class PrototypeOverlay { QuickControls, Look }

/**
 * Single physical capture hierarchy for every device posture. The Activity remains
 * portrait-locked; orientation changes only content rotation, gesture interpretation,
 * pointer mapping, and deterministic scope slots.
 */
@Composable
internal fun PhysicalCaptureLayout(
    state: CaptureUiState,
    dispatch: CaptureDispatch,
    preview: CapturePreview = CapturePreview(),
    monitor: @Composable () -> Unit,
    renderProfiles: RenderProfileQuickState,
    onSelectRenderProfile: (com.rawr.camera.model.RenderProfileSelection) -> Unit,
    onOpenSettings: () -> Unit,
    latestImageUri: Uri?,
    onOpenLatestImage: () -> Unit,
    onOpenRenderer: () -> Unit,
    onOpenFilmSimSettings: () -> Unit,
    onOpenMultiframeSettings: () -> Unit = {},
    onOpenLensSettings: (String) -> Unit = {},
    modifier: Modifier,
    filmQuick: FilmSimQuickState? = null,
    onFilmEvent: (CaptureFilmEvent) -> Unit = {},
    quick: ViewfinderQuickState = ViewfinderQuickState(),
    onQuickEvent: (CaptureQuickEvent) -> Unit = {},
    videoControls: VideoControlState = VideoControlState(),
    onToggleVideoRecording: () -> Unit = {}
) {
    val prototype = state.captureLayout == CaptureControlLayout.Prototype
    val videoLocked = videoControls.busy || videoControls.recording
    val isVideo = state.captureMode == CaptureMode.Video
    val videoBleed = isVideo && state.videoResolution != VideoResolutionMode.OPEN_GATE
    val lensGroups = remember(prototype, state.capabilities.lenses) {
        if (prototype) physicalLensGroups(state.capabilities.lenses) else emptyList()
    }
    var showViewfinderControls by rememberSaveable(prototype) { mutableStateOf(false) }
    var prototypeRulers by rememberSaveable(prototype) { mutableStateOf(PrototypeRulerPanel.Exposure) }
    var overlay by remember(prototype) { mutableStateOf<PrototypeOverlay?>(null) }
    // Variants swap in for the lens rail; they are not a panel, so no scrim and the top bar stays live.
    var lensPickerOpen by remember(prototype) { mutableStateOf(false) }
    var quickPage by rememberSaveable { mutableIntStateOf(0) }
    var comparingLook by remember { mutableStateOf(false) }
    var drawerHeightPx by remember { mutableIntStateOf(0) }
    var pullDistance by remember(prototype) { mutableStateOf<Float?>(null) }
    val quickControlsOpen = overlay == PrototypeOverlay.QuickControls
    val lookOpen = overlay == PrototypeOverlay.Look
    val panelVisible = overlay != null

    fun openPrototypePanel(panel: PrototypeOverlay) {
        lensPickerOpen = false
        dispatch(CloseTopBarPanels)
        dispatch(CloseFocusSelector)
        overlay = panel
    }

    fun closePrototypePanels() {
        overlay = null
        lensPickerOpen = false
        pullDistance = null
    }

    fun openViewfinderPanel(whiteBalance: Boolean) {
        closePrototypePanels()
        dispatch(if (whiteBalance) ToggleWhiteBalancePanel else ToggleMonitorPanel)
    }

    LaunchedEffect(videoLocked) {
        if (videoLocked) lensPickerOpen = false
    }
    BackHandler(prototype && (panelVisible || lensPickerOpen || state.monitorPanelOpen || state.whiteBalancePanelOpen)) {
        closePrototypePanels()
        dispatch(CloseTopBarPanels)
    }

    val drag = pullDistance
    val targetShift = when {
        drag != null -> drag.roundToInt().coerceIn(0, drawerHeightPx)
        quickControlsOpen -> drawerHeightPx
        else -> 0
    }
    val drawerShift by animateIntAsState(targetShift, if (drag == null) tween(220) else snap(), label = "quick controls")

    BoxWithConstraints(modifier) {
        val topMonitorHeight = if (prototype) 0.dp else CaptureDimens.MonitorHeight
        val bottomMonitorHeight = CaptureDimens.MonitorHeight + if (prototype) 0.dp else CaptureDimens.VideoMonitorBottomInset
        val controlsHeight = when (state.captureLayout) {
            CaptureControlLayout.Prototype -> PrototypeControlsHeight
            CaptureControlLayout.Compact -> CaptureDimens.CompactVideoControlsMinimumHeight
            CaptureControlLayout.Classic -> CaptureDimens.VideoControlsClassicHeight
        }
        val viewfinderMaxHeight = (maxHeight - CaptureDimens.TopBarHeight - topMonitorHeight -
            bottomMonitorHeight - controlsHeight).coerceAtLeast(1.dp)
        val viewfinderWidth = minOf(maxWidth, viewfinderMaxHeight * .75f)
        val photoFrame = DpSize(viewfinderWidth, viewfinderWidth * 4f / 3f)
        // A little taller than the Look drawer; longer pages scroll inside it.
        val maxDrawerHeight = (maxHeight - CaptureDimens.TopBarHeight - 100.dp).coerceIn(140.dp, PrototypeControlsHeight + 100.dp)

        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            CaptureTopBar(
                state, dispatch, onOpenSettings, videoLocked = videoLocked,
                onOpenPrototypeMonitoring = if (prototype) ({ openViewfinderPanel(whiteBalance = false) }) else null,
                controlsEnabled = !panelVisible
            )
            if (!prototype) {
                Box(Modifier.background(CaptureColors.Surface)) { monitor() }
            }
            val body = Modifier.fillMaxWidth().weight(1f)
            Box(if (prototype) body.clipToBounds().background(Color.Black) else body) {
                val contentPosition = if (prototype) Modifier.offset { IntOffset(0, drawerShift) } else Modifier
                val bodySemantics = if (panelVisible) Modifier.semantics { hideFromAccessibility() } else Modifier
                Box(Modifier.fillMaxSize().then(contentPosition).then(bodySemantics)) {
                    CaptureViewfinder(
                        state = state,
                        dispatch = dispatch,
                        preview = preview,
                        renderProfiles = renderProfiles.copy(locked = isVideo && videoLocked),
                        onSelectRenderProfile = onSelectRenderProfile,
                        modifier = Modifier.viewfinderFrame(videoBleed, viewfinderWidth)
                            .align(Alignment.TopCenter),
                        slotFrame = photoFrame,
                        forceCompact = isVideo,
                        forceTonemapStrip = isVideo,
                        filmQuick = filmQuick,
                        onFilmEvent = onFilmEvent,
                        quick = quick.copy(locked = isVideo && videoLocked),
                        onQuickEvent = onQuickEvent,
                        showControls = !prototype || showViewfinderControls,
                        onCompactScrub = if (prototype) ({ prototypeRulers = it }) else null,
                        onPullProgress = if (prototype) ({ pullDistance = it }) else null,
                        onPullDown = if (prototype && !panelVisible) {
                            { openPrototypePanel(PrototypeOverlay.QuickControls) }
                        } else null,
                        onSwipeUp = if (prototype && !panelVisible && !videoLocked) {
                            { openPrototypePanel(PrototypeOverlay.Look) }
                        } else null
                    )
                    if (isVideo && videoControls.recording) {
                        VideoRecordTimer(
                            status = videoControls.status,
                            dropped = videoControls.timing?.dropped,
                            orientation = state.orientation,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                            showDropCount = !prototype
                        )
                    }
                    // Anchor to the same photo frame in all modes. Standard Video extends behind the tray.
                    Column(Modifier.fillMaxSize()) {
                        Spacer(Modifier.height(photoFrame.height))
                        val tray = Modifier.fillMaxWidth().weight(1f)
                        if (prototype) {
                            PrototypeCaptureControls(
                                state = state,
                                dispatch = dispatch,
                                latestImageUri = latestImageUri,
                                onOpenLatestImage = onOpenLatestImage,
                                onOpenRenderer = onOpenRenderer,
                                onOpenFilmSimSettings = onOpenFilmSimSettings,
                                onOpenMultiframeSettings = onOpenMultiframeSettings,
                                onOpenLensSettings = onOpenLensSettings,
                                onOpenWhiteBalance = { openViewfinderPanel(whiteBalance = true) },
                                videoControls = videoControls,
                                onToggleVideoRecording = onToggleVideoRecording,
                                overlay = videoBleed,
                                selectedRulers = prototypeRulers,
                                onSelectRulers = { prototypeRulers = it },
                                showViewfinderControls = showViewfinderControls,
                                onToggleViewfinderControls = {
                                    showViewfinderControls = !showViewfinderControls
                                    if (!showViewfinderControls) dispatch(CloseFocusSelector)
                                },
                                lensPickerOpen = lensPickerOpen,
                                lensGroups = lensGroups,
                                preferredLensVariants = quick.prototypeLensVariants,
                                onOpenLensPicker = {
                                    dispatch(CloseTopBarPanels)
                                    dispatch(CloseFocusSelector)
                                    lensPickerOpen = true
                                },
                                onCloseLensPicker = { lensPickerOpen = false },
                                onPickLensVariant = { lens ->
                                    onQuickEvent(CaptureQuickEvent.PreferLensVariant(lens))
                                    if (lens != state.selectedLensId) dispatch(SelectLens(lens))
                                    lensPickerOpen = false
                                },
                                onOpenQuickControls = { openPrototypePanel(PrototypeOverlay.QuickControls) },
                                onOpenLook = { openPrototypePanel(PrototypeOverlay.Look) },
                                modifier = tray
                            )
                        } else {
                            CaptureControls(
                                state = state,
                                dispatch = dispatch,
                                latestImageUri = latestImageUri,
                                onOpenLatestImage = onOpenLatestImage,
                                onOpenRenderer = onOpenRenderer,
                                onOpenFilmSimSettings = onOpenFilmSimSettings,
                                onOpenMultiframeSettings = onOpenMultiframeSettings,
                                onOpenLensSettings = onOpenLensSettings,
                                dcp = quick.dcps.firstOrNull { it.lensId == state.selectedLensId },
                                onSelectDcp = { file -> onQuickEvent(CaptureQuickEvent.SelectDcp(state.selectedLensId, file)) },
                                videoControls = videoControls,
                                onToggleVideoRecording = onToggleVideoRecording,
                                overlay = videoBleed,
                                modifier = if (!isVideo && state.captureLayout == CaptureControlLayout.Classic) {
                                    Modifier.fillMaxWidth().height(controlsHeight)
                                } else tray
                            )
                        }
                    }
                }
                if (prototype && (quickControlsOpen || drawerShift > 0)) {
                    Box(
                        Modifier.matchParentSize().background(Color.Black.copy(alpha = .28f))
                            .then(if (quickControlsOpen) Modifier.prototypeVerticalSwipe(false) { closePrototypePanels() } else Modifier)
                            .captureClickable(
                                shape = RectangleShape,
                                onClick = { closePrototypePanels() }
                            )
                            .testTag(CaptureTestTags.prototypePanelItem("panel_scrim"))
                            .semantics { contentDescription = "Close capture panel" }
                    )
                }
                if (prototype && comparingLook) {
                    // So it is obvious the preview is showing the look without your changes.
                    Box(Modifier.align(Alignment.TopCenter).padding(top = 12.dp).testTag(CaptureTestTags.prototypePanelItem("look_compare_badge"))
                        .background(Color.Black.copy(alpha = .62f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) { PrototypeText("Before", PrototypeTextColor, size = 12, emphasized = true, overPreview = true) }
                }
                if (prototype) Box(Modifier.matchParentSize()) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = lookOpen,
                        modifier = Modifier.align(Alignment.BottomCenter),
                        enter = slideInVertically(tween(220)) { it },
                        exit = slideOutVertically(tween(220)) { it }
                    ) {
                        PrototypeLookControls(
                            state = state,
                            dispatch = dispatch,
                            renderProfiles = renderProfiles,
                            onSelectRenderProfile = onSelectRenderProfile,
                            filmQuick = filmQuick,
                            onFilmEvent = onFilmEvent,
                            videoMode = isVideo,
                            onCompare = { comparingLook = it; onQuickEvent(CaptureQuickEvent.CompareLook(it)) },
                            onClose = { closePrototypePanels() },
                            modifier = Modifier.fillMaxWidth().height(PrototypeControlsHeight)
                        )
                    }
                }
                if (prototype && (quickControlsOpen || drag != null || drawerShift > 0)) {
                    PrototypeQuickControls(
                        state = state,
                        dispatch = dispatch,
                        videoLocked = videoLocked,
                        quick = quick,
                        onQuickEvent = onQuickEvent,
                        initialPage = quickPage,
                        onPageChange = { quickPage = it },
                        onClose = { closePrototypePanels() },
                        onSelectExposureMode = { mode ->
                            dispatch(SetExposureMode(mode))
                            prototypeRulers = PrototypeRulerPanel.Exposure
                        },
                        onOpenMonitoring = { openViewfinderPanel(whiteBalance = false) },
                        onOpenSettings = { closePrototypePanels(); onOpenSettings() },
                        onOpenRenderer = { closePrototypePanels(); onOpenRenderer() },
                        modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().heightIn(max = maxDrawerHeight)
                            .onSizeChanged { drawerHeightPx = it.height }
                            .offset { IntOffset(0, drawerShift - drawerHeightPx) }
                    )
                }
            }
            Box(
                Modifier.fillMaxWidth().height(CaptureDimens.MonitorHeight)
                    .background(if (prototype) Color.Black else CaptureColors.Surface)
            ) {
                when {
                    isVideo && (!prototype || videoControls.recording) ->
                        VideoTimingMonitor(videoControls, showAudioMeter = !prototype)
                    prototype -> monitor()
                }
            }
            if (!prototype) Spacer(Modifier.height(CaptureDimens.VideoMonitorBottomInset))
        }
    }
}

/**
 * Viewfinder box for the current mode. The Activity is portrait-locked, so a
 * landscape 16:9 recording presents as a 9:16 box; Open Gate matches the ~4:3
 * sensor and uses exactly the photo box.
 *
 * 16:9 boxes are full-bleed width and may run taller than the remaining space
 * (unbounded height, never scaled down); the overflow draws behind the shutter
 * cluster. Native presentation is aspect-fit and the idle preview is cropped
 * to the exact record rect, so the box fills with no bars and framing never
 * jumps at record start. No image work happens here — only box sizing.
 */
private fun Modifier.viewfinderFrame(videoBleed: Boolean, photoWidth: Dp): Modifier = if (videoBleed) {
    this.fillMaxWidth()
        .wrapContentHeight(Alignment.Top, unbounded = true)
        .aspectRatio(9f / 16f)
} else {
    this.width(photoWidth).aspectRatio(3f / 4f)
}
