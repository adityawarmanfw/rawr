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
import com.rawr.camera.model.ViewfinderQuickState
import com.rawr.camera.model.CaptureMode
import com.rawr.camera.model.CaptureUiState
import com.rawr.camera.model.FilmSimQuickState
import com.rawr.camera.model.RenderProfileQuickState
import com.rawr.camera.model.physicalLensGroups
import com.rawr.camera.video.VideoResolutionMode
import kotlin.math.roundToInt
import com.rawr.camera.ui.controls.ControlTray
import com.rawr.camera.ui.controls.ControlTrayHeight
import com.rawr.camera.ui.controls.RulerPanel
import com.rawr.camera.ui.controls.VideoControlState
import com.rawr.camera.ui.controls.VideoRecordTimer
import com.rawr.camera.ui.drawers.LookControls
import com.rawr.camera.ui.drawers.QuickControlsDrawer
import com.rawr.camera.ui.viewfinder.CaptureViewfinder
import com.rawr.camera.ui.viewfinder.VideoTimingMonitor

private enum class DrawerOverlay { QuickControls, Look }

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
    val videoLocked = videoControls.busy || videoControls.recording
    val isVideo = state.captureMode == CaptureMode.Video
    val videoBleed = isVideo && state.videoResolution != VideoResolutionMode.OPEN_GATE
    val lensGroups = remember(state.capabilities.lenses) { physicalLensGroups(state.capabilities.lenses) }
    var showViewfinderControls by rememberSaveable { mutableStateOf(false) }
    var rulers by rememberSaveable { mutableStateOf(RulerPanel.Exposure) }
    var overlay by remember { mutableStateOf<DrawerOverlay?>(null) }
    // Variants swap in for the lens rail; they are not a panel, so no scrim and the top bar stays live.
    var lensPickerOpen by remember { mutableStateOf(false) }
    var quickPage by rememberSaveable { mutableIntStateOf(0) }
    var comparingLook by remember { mutableStateOf(false) }
    var drawerHeightPx by remember { mutableIntStateOf(0) }
    var pullDistance by remember { mutableStateOf<Float?>(null) }
    val quickControlsOpen = overlay == DrawerOverlay.QuickControls
    val lookOpen = overlay == DrawerOverlay.Look
    val panelVisible = overlay != null

    fun openDrawer(panel: DrawerOverlay) {
        lensPickerOpen = false
        dispatch(CloseTopBarPanels)
        dispatch(CloseFocusSelector)
        overlay = panel
    }

    fun closeDrawers() {
        overlay = null
        lensPickerOpen = false
        pullDistance = null
    }

    fun openViewfinderPanel(whiteBalance: Boolean) {
        closeDrawers()
        dispatch(if (whiteBalance) ToggleWhiteBalancePanel else ToggleMonitorPanel)
    }

    LaunchedEffect(videoLocked) {
        if (videoLocked) lensPickerOpen = false
    }
    BackHandler((panelVisible || lensPickerOpen || state.monitorPanelOpen || state.whiteBalancePanelOpen)) {
        closeDrawers()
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
        val viewfinderMaxHeight = (maxHeight - CaptureDimens.TopBarHeight - CaptureDimens.MonitorHeight -
            ControlTrayHeight).coerceAtLeast(1.dp)
        val viewfinderWidth = minOf(maxWidth, viewfinderMaxHeight * .75f)
        val photoFrame = DpSize(viewfinderWidth, viewfinderWidth * 4f / 3f)
        // A little taller than the Look drawer; longer pages scroll inside it.
        val maxDrawerHeight = (maxHeight - CaptureDimens.TopBarHeight - 100.dp).coerceIn(140.dp, ControlTrayHeight + 100.dp)

        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            CaptureTopBar(
                state, dispatch, onOpenSettings, videoLocked = videoLocked,
                onOpenMonitoring = { openViewfinderPanel(whiteBalance = false) },
                controlsEnabled = !panelVisible
            )
            Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().background(Color.Black)) {
                val contentPosition = Modifier.offset { IntOffset(0, drawerShift) }
                val bodySemantics = if (panelVisible) Modifier.semantics { hideFromAccessibility() } else Modifier
                Box(Modifier.fillMaxSize().then(contentPosition).then(bodySemantics)) {
                    CaptureViewfinder(
                        state = state,
                        dispatch = dispatch,
                        preview = preview,
                        modifier = Modifier.viewfinderFrame(videoBleed, viewfinderWidth)
                            .align(Alignment.TopCenter),
                        slotFrame = photoFrame,
                        quick = quick,
                        showControls = showViewfinderControls,
                        onParamScrub = { rulers = it },
                        onPullProgress = { pullDistance = it },
                        onPullDown = if (!panelVisible) {
                            { openDrawer(DrawerOverlay.QuickControls) }
                        } else null,
                        onSwipeUp = if (!panelVisible && !videoLocked) {
                            { openDrawer(DrawerOverlay.Look) }
                        } else null
                    )
                    if (isVideo && videoControls.recording) {
                        VideoRecordTimer(
                            status = videoControls.status,
                            dropped = videoControls.timing?.dropped,
                            orientation = state.orientation,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                            showDropCount = false
                        )
                    }
                    // Anchor to the same photo frame in all modes. Standard Video extends behind the tray.
                    Column(Modifier.fillMaxSize()) {
                        Spacer(Modifier.height(photoFrame.height))
                        val tray = Modifier.fillMaxWidth().weight(1f)
                        ControlTray(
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
                            selectedRulers = rulers,
                            onSelectRulers = { rulers = it },
                            showViewfinderControls = showViewfinderControls,
                            onToggleViewfinderControls = {
                                showViewfinderControls = !showViewfinderControls
                                if (!showViewfinderControls) dispatch(CloseFocusSelector)
                            },
                            lensPickerOpen = lensPickerOpen,
                            lensGroups = lensGroups,
                            preferredLensVariants = quick.lensVariants,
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
                            onOpenQuickControls = { openDrawer(DrawerOverlay.QuickControls) },
                            onOpenLook = { openDrawer(DrawerOverlay.Look) },
                            modifier = tray
                        )
                    }
                }
                if ((quickControlsOpen || drawerShift > 0)) {
                    Box(
                        Modifier.matchParentSize().background(Color.Black.copy(alpha = .28f))
                            .then(if (quickControlsOpen) Modifier.verticalSwipe(false) { closeDrawers() } else Modifier)
                            .captureClickable(
                                shape = RectangleShape,
                                onClick = { closeDrawers() }
                            )
                            .testTag(CaptureTestTags.panelItem("panel_scrim"))
                            .semantics { contentDescription = "Close capture panel" }
                    )
                }
                if (comparingLook) {
                    // So it is obvious the preview is showing the look without your changes.
                    Box(Modifier.align(Alignment.TopCenter).padding(top = 12.dp).testTag(CaptureTestTags.panelItem("look_compare_badge"))
                        .background(Color.Black.copy(alpha = .62f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) { CaptureText("Before", LabelColor, size = 12, emphasized = true, overPreview = true) }
                }
                Box(Modifier.matchParentSize()) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = lookOpen,
                        modifier = Modifier.align(Alignment.BottomCenter),
                        enter = slideInVertically(tween(220)) { it },
                        exit = slideOutVertically(tween(220)) { it }
                    ) {
                        LookControls(
                            state = state,
                            dispatch = dispatch,
                            renderProfiles = renderProfiles,
                            onSelectRenderProfile = onSelectRenderProfile,
                            filmQuick = filmQuick,
                            onFilmEvent = onFilmEvent,
                            videoMode = isVideo,
                            onCompare = { comparingLook = it; onQuickEvent(CaptureQuickEvent.CompareLook(it)) },
                            onClose = { closeDrawers() },
                            modifier = Modifier.fillMaxWidth().height(ControlTrayHeight)
                        )
                    }
                }
                if ((quickControlsOpen || drag != null || drawerShift > 0)) {
                    QuickControlsDrawer(
                        state = state,
                        dispatch = dispatch,
                        videoLocked = videoLocked,
                        quick = quick,
                        onQuickEvent = onQuickEvent,
                        initialPage = quickPage,
                        onPageChange = { quickPage = it },
                        onClose = { closeDrawers() },
                        onSelectExposureMode = { mode ->
                            dispatch(SetExposureMode(mode))
                            rulers = RulerPanel.Exposure
                        },
                        onOpenMonitoring = { openViewfinderPanel(whiteBalance = false) },
                        onOpenSettings = { closeDrawers(); onOpenSettings() },
                        onOpenRenderer = { closeDrawers(); onOpenRenderer() },
                        modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().heightIn(max = maxDrawerHeight)
                            .onSizeChanged { drawerHeightPx = it.height }
                            .offset { IntOffset(0, drawerShift - drawerHeightPx) }
                    )
                }
            }
            Box(
                Modifier.fillMaxWidth().height(CaptureDimens.MonitorHeight)
                    .background(Color.Black)
            ) {
                if (isVideo && videoControls.recording) VideoTimingMonitor(videoControls, showAudioMeter = false)
                else monitor()
            }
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
