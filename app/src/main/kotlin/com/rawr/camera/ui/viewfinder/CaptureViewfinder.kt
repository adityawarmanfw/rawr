package com.rawr.camera.ui.viewfinder

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.rawr.camera.architecture.ActivateSpotAe
import com.rawr.camera.architecture.CancelSelfTimer
import com.rawr.camera.architecture.CaptureDispatch
import com.rawr.camera.architecture.CloseFocusSelector
import com.rawr.camera.architecture.FocusAt
import com.rawr.camera.architecture.ToggleMonitorPanel
import com.rawr.camera.architecture.ToggleWhiteBalancePanel
import com.rawr.camera.model.*
import com.rawr.camera.ui.CaptureDimens
import com.rawr.camera.ui.CapturePreview
import com.rawr.camera.ui.CaptureTestTags
import com.rawr.camera.ui.LocalCaptureHaptics
import com.rawr.camera.ui.controls.RulerPanel
import com.rawr.camera.ui.drawers.MonitoringPalette
import com.rawr.camera.ui.drawers.WhiteBalancePalette
import com.rawr.camera.ui.verticalSwipes

@Composable
internal fun CaptureViewfinder(
    state: CaptureUiState,
    dispatch: CaptureDispatch,
    preview: CapturePreview,
    modifier: Modifier,
    /**
     * Top-centered frame for controls and modal palettes (the photo 3:4 frame).
     * Keeps their geometry identical across modes and video resolutions when
     * the viewfinder box itself is taller. Null = this box.
     */
    slotFrame: DpSize? = null,
    quick: ViewfinderQuickState = ViewfinderQuickState(),
    showControls: Boolean = true,
    onParamScrub: ((RulerPanel) -> Unit)? = null,
    onPullProgress: ((Float?) -> Unit)? = null,
    onPullDown: (() -> Unit)? = null,
    onSwipeUp: (() -> Unit)? = null
) {
    val haptics = LocalCaptureHaptics.current
    Box(
        modifier
            .background(Color(0xFF263039))
            .testTag(CaptureTestTags.VIEWFINDER)
            .semantics { contentDescription = "Camera viewfinder" },
        contentAlignment = Alignment.Center
    ) {
        preview.content(Modifier.matchParentSize())
        if (!preview.nativeContent) {
            MonitoringOverlay(state.armedOverlays, state.falseColorManual, Modifier.matchParentSize())
        }
        GridOverlay(state.grid, Modifier.matchParentSize(), clearCenter = quick.levelMeterEnabled)
        if (quick.levelMeterEnabled) LevelMeterOverlay(Modifier.matchParentSize())

        var viewfinderSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
        // Focus selector swaps the bottom slot to focus controls instead of
        // overlaying them. Monitor/render/white-balance palettes remain modal.
        val focusOnly =
            showControls && state.focus.selectorOpen && !state.monitorPanelOpen &&
                !state.whiteBalancePanelOpen
        val modalOpen = state.monitorPanelOpen || state.whiteBalancePanelOpen
        val popupOpen = focusOnly || modalOpen
        Box(
            Modifier
                .matchParentSize()
                .onSizeChanged { viewfinderSize = it }
                .then(
                    if (!popupOpen) {
                        Modifier.pointerInput(state.orientation, state.exposureControl.mode) {
                            detectTapGestures(
                                onTap = { offset ->
                                    if (viewfinderSize.width > 0 && viewfinderSize.height > 0) {
                                        haptics.selection()
                                        dispatch(FocusAt(offset.toNormalized(viewfinderSize)))
                                    }
                                },
                                onLongPress = { offset ->
                                    if (state.exposureControl.mode == ExposureMode.Auto &&
                                        viewfinderSize.width > 0 && viewfinderSize.height > 0
                                    ) {
                                        haptics.longPress()
                                        dispatch(ActivateSpotAe(offset.toNormalized(viewfinderSize)))
                                    }
                                }
                            )
                        }
                    } else {
                        Modifier
                    }
                )
                .then(
                    if (!popupOpen && (onPullDown != null || onSwipeUp != null)) {
                        Modifier.verticalSwipes(onPullProgress, onPullDown, onSwipeUp)
                    } else Modifier
                )
        )

        ScopeLayer(state, dispatch, preview)
        Box(Modifier.matchParentSize().then(if (popupOpen) Modifier else Modifier.zIndex(2f))) {
            if (preview.nativeContent) preview.faceOverlay() else FaceBoxes(state.faceDetections)
            AfTarget(state, dispatch)
            SpotAeTarget(state, dispatch)
        }

        // Wrapper stays a direct child so the focus-only zIndex still lifts the
        // slot above the z20 dismiss scrim, and modal palettes still cover it.
        val controlFrameModifier = Modifier
            .align(Alignment.TopCenter)
            .then(if (slotFrame != null) Modifier.size(slotFrame) else Modifier.matchParentSize())
        Box(
            controlFrameModifier
                .then(if (focusOnly) Modifier.zIndex(21f) else Modifier)
        ) {
            if (showControls) ViewfinderBottomSlot(
                state = state,
                dispatch = dispatch,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(
                        start = CaptureDimens.ViewfinderHorizontalPadding,
                        end = CaptureDimens.ViewfinderHorizontalPadding,
                        bottom = CaptureDimens.ViewfinderBottomPadding
                    ),
                onParamScrub = onParamScrub
            )
        }

        if (popupOpen) {
            // Focus bottom controls sit above the scrim (z21 vs z20) so they stay
            // interactive; taps on the image area still dismiss. Modal palettes
            // keep full coverage.
            Box(
                Modifier
                    .matchParentSize()
                    .zIndex(20f)
                    .pointerInput(
                        state.focus.selectorOpen,
                        state.monitorPanelOpen,
                        state.whiteBalancePanelOpen
                    ) {
                        detectTapGestures(
                            onTap = {
                                if (state.focus.selectorOpen) dispatch(CloseFocusSelector)
                                if (state.monitorPanelOpen) dispatch(ToggleMonitorPanel)
                                if (state.whiteBalancePanelOpen) dispatch(ToggleWhiteBalancePanel)
                            }
                        )
                    }
            )
        }
        if (modalOpen) {
            // Palettes share the photo control frame, even when the video preview
            // bleeds below it. Keep the wrapper above the full-preview dismiss scrim.
            Box(controlFrameModifier.zIndex(21f)) {
                val paletteModifier = Modifier.align(Alignment.BottomCenter)
                    .padding(horizontal = 10.dp, vertical = 10.dp).widthIn(max = 380.dp).fillMaxWidth()
                if (state.monitorPanelOpen) {
                    MonitoringPalette(state, dispatch, { dispatch(ToggleMonitorPanel) }, paletteModifier)
                } else {
                    WhiteBalancePalette(state, dispatch, { dispatch(ToggleWhiteBalancePanel) }, paletteModifier)
                }
            }
        }
        if (state.captureFlash) Box(Modifier.matchParentSize().background(Color.White.copy(alpha = .12f)))
        Box(controlFrameModifier.zIndex(3f)) {
            if (state.capabilities.lensUnavailable) {
                LensUnavailableNotice(state.orientation, Modifier.align(Alignment.Center))
            } else if (state.capabilities.profileError.isNotEmpty()) {
                ProfileErrorNotice(state.capabilities.profileError, state.orientation, Modifier.align(Alignment.Center))
            }
            // One status pill for every capture wait, in one place: moving it
            // while it fades out left an empty pill behind.
            CaptureStatusNotice(
                longExposure = state.longExposure,
                holdActive = state.bracketHoldActive,
                restoringPreview = state.restoringPreview,
                stacked = state.experimentalMultiframeEnabled && state.captureMode == CaptureMode.Photo,
                orientation = state.orientation,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 56.dp),
                fullSizeBinnedStills = state.fullSizeBinnedStills,
                fullSizeBurstsToSingle = state.fullSizeBurstsToSingle
            )
        }
        state.selfTimerRemainingMs?.let { remaining ->
            SelfTimerCountdownOverlay(
                remainingMs = remaining,
                orientation = state.orientation,
                onCancel = {
                    haptics.selection()
                    dispatch(CancelSelfTimer)
                },
                modifier = Modifier.matchParentSize().zIndex(3f)
            )
        }
    }
}

/**
 * Viewfinder bottom slot: the scrubbable ISO · SS · EV · WB · AF row, or the focus controls while the focus
 * selector is open. Anchored to the bottom of the photo 3:4 frame inside the viewfinder box, so its position is
 * identical across capture modes and video resolutions.
 */
@Composable
internal fun ViewfinderBottomSlot(
    state: CaptureUiState,
    dispatch: CaptureDispatch,
    modifier: Modifier = Modifier,
    onParamScrub: ((RulerPanel) -> Unit)? = null
) {
    Column(modifier) {
        if (state.focus.selectorOpen) {
            // Same slot, same height: the focus mode buttons and MF rail replace the row.
            FocusBottomControls(state, dispatch, Modifier.fillMaxWidth())
        } else {
            ViewfinderParamRow(
                state = state,
                dispatch = dispatch,
                modifier = Modifier.fillMaxWidth().pointerInput(Unit) {
                    // Plain taps between the buttons must not fall through to tap-to-focus.
                    detectTapGestures(onTap = {})
                },
                onScrub = onParamScrub
            )
        }
    }
}

private fun Offset.toNormalized(size: androidx.compose.ui.unit.IntSize) = NormalizedPoint(
    x = x / size.width,
    y = y / size.height
)
