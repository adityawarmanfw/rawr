package com.rawr.camera.ui.controls

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.rawr.camera.architecture.*
import com.rawr.camera.model.*
import com.rawr.camera.ui.icons.Icons
import com.rawr.camera.ui.icons.outlined.Tune
import com.rawr.camera.ui.CaptureButton
import com.rawr.camera.ui.CaptureColors
import com.rawr.camera.ui.CaptureDimens
import com.rawr.camera.ui.CaptureTestTags
import com.rawr.camera.ui.CaptureText
import com.rawr.camera.ui.ContrastIcon
import com.rawr.camera.ui.LabelColor
import com.rawr.camera.ui.MutedLabelColor
import com.rawr.camera.ui.TileColor
import com.rawr.camera.ui.uprightInLandscape

internal val CameraRowHeight = 48.dp
private val PlateActionHeight = 46.dp
private val PlateRowGap = 8.dp
private val PlateHeight = PlateActionHeight * 2 + PlateRowGap
/** Room above and below the buttons so the plate's corners frame the labels instead of running along them. */
private val PlateBleed = 6.dp
private val PlateBoxHeight = PlateHeight + PlateBleed * 2
private val FooterHeight = 48.dp
private val FooterOverlap = 12.dp
private val PlateSide = 54.dp
internal val ShutterDiameter = 72.dp
internal val ShutterTouchSize = 80.dp
private val ModeButtonWidth = 48.dp
private val ModeButtonGap = 10.dp
/** The plate hugs the shutter: a fixed slot per side and a centre just wider than the shutter's touch area. */
private val PlateSlot = 60.dp
private val PlateCenter = 90.dp
/** Horizontal clearance between a slot's label and the plate's edge. */
private val PlateMargin = 16.dp
private val PlateWidth = PlateSlot * 2 + PlateCenter + PlateMargin * 2
internal val PreviewLabelMuted = Color(0xFFD1D3D4)
internal val UtilitySize = 34.dp
internal val UtilityCorner = 9.dp
internal val UtilityShape = RoundedCornerShape(UtilityCorner)
internal val ControlTrayHeight = CameraRowHeight + CaptureDimens.ExposureControlHeight + PlateBoxHeight + FooterHeight - FooterOverlap
internal enum class RulerPanel { Exposure, Focus, WhiteBalance }

private val ExposureCycle = listOf(
    ExposureMode.Auto,
    ExposureMode.ShutterPriority,
    ExposureMode.IsoPriority,
    ExposureMode.Manual
)

@Composable
internal fun ControlTray(
    state: CaptureUiState,
    dispatch: CaptureDispatch,
    latestImageUri: Uri?,
    onOpenLatestImage: () -> Unit,
    onOpenRenderer: () -> Unit,
    onOpenFilmSimSettings: () -> Unit,
    onOpenMultiframeSettings: () -> Unit,
    onOpenLensSettings: (String) -> Unit,
    onOpenWhiteBalance: () -> Unit,
    videoControls: VideoControlState,
    onToggleVideoRecording: () -> Unit,
    overlay: Boolean,
    selectedRulers: RulerPanel,
    onSelectRulers: (RulerPanel) -> Unit,
    showViewfinderControls: Boolean,
    onToggleViewfinderControls: () -> Unit,
    lensPickerOpen: Boolean,
    lensGroups: List<PhysicalLensGroup>,
    preferredLensVariants: Map<String, String>,
    onOpenLensPicker: () -> Unit,
    onCloseLensPicker: () -> Unit,
    onPickLensVariant: (String) -> Unit,
    onOpenQuickControls: () -> Unit,
    onOpenLook: () -> Unit,
    modifier: Modifier
) {
    val photo = state.captureMode == CaptureMode.Photo
    val videoLocked = !photo && (videoControls.busy || videoControls.recording)
    val mutedLabel = if (overlay) PreviewLabelMuted else MutedLabelColor
    val rulers = when (selectedRulers) {
        RulerPanel.Focus -> if (state.focus.mode == FocusMode.Mf) selectedRulers else RulerPanel.Exposure
        RulerPanel.WhiteBalance -> if (state.whiteBalanceMode == WhiteBalanceMode.ManualTempTint) {
            selectedRulers
        } else {
            RulerPanel.Exposure
        }
        RulerPanel.Exposure -> selectedRulers
    }
    // A preset picked in the palette uses the same ruler row as a long press on WB.
    LaunchedEffect(state.whiteBalanceMode) {
        if (state.whiteBalanceMode == WhiteBalanceMode.ManualTempTint) onSelectRulers(RulerPanel.WhiteBalance)
    }
    LaunchedEffect(state.focus.mode) {
        if (state.focus.mode == FocusMode.Mf) onSelectRulers(RulerPanel.Focus)
    }

    Column(
        modifier.then(if (overlay) Modifier else Modifier.background(Color.Black)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom
    ) {
        Row(
            Modifier.fillMaxWidth().height(CameraRowHeight).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            val manualWb = state.whiteBalanceMode == WhiteBalanceMode.ManualTempTint
            val wbLabel = when (state.whiteBalanceMode) {
                WhiteBalanceMode.Auto -> "AWB"
                WhiteBalanceMode.ManualTempTint -> "MWB"
                else -> "WB"
            }
            CaptureButton(
                tag = CaptureTestTags.WB_BUTTON,
                description = "White balance: ${state.whiteBalanceMode.label}",
                modifier = Modifier.size(48.dp),
                onClick = onOpenWhiteBalance,
                onHold = if (state.capabilities.manualWhiteBalanceSupported) ({
                    dispatch(CloseTopBarPanels)
                    dispatch(SetWhiteBalanceMode(WhiteBalanceMode.ManualTempTint))
                    onSelectRulers(RulerPanel.WhiteBalance)
                }) else null,
                holdLabel = "Manual white balance",
                doubleTapLabel = "Auto white balance",
                onDoubleTap = {
                    dispatch(CloseTopBarPanels)
                    dispatch(SetWhiteBalanceMode(WhiteBalanceMode.Auto))
                    onSelectRulers(RulerPanel.Exposure)
                }
            ) {
                CaptureText(
                    wbLabel, if (manualWb) CaptureColors.Accent else mutedLabel, state.orientation, overPreview = overlay
                )
            }
            LensRail(
                state = state,
                groups = lensGroups,
                preferredVariants = preferredLensVariants,
                enabled = !videoLocked,
                overPreview = overlay,
                pickerOpen = lensPickerOpen,
                onOpenPicker = onOpenLensPicker,
                onClosePicker = onCloseLensPicker,
                onPickVariant = onPickLensVariant,
                onSelectLens = { dispatch(SelectLens(it)) },
                onOpenLensSettings = onOpenLensSettings,
                modifier = Modifier.weight(1f)
            )
            val focus = state.focus.mode
            val mfSupported = state.capabilities.manualFocus.supported
            val canLockAf = state.capabilities.tapAfSupported
            CaptureButton(
                tag = CaptureTestTags.FOCUS_BUTTON,
                description = when (focus) {
                    FocusMode.Af -> "Focus mode: Autofocus"
                    FocusMode.AfLock -> "Focus mode: Autofocus locked"
                    FocusMode.Mf -> "Focus mode: Manual focus"
                },
                modifier = Modifier.size(48.dp),
                enabled = mfSupported || canLockAf || focus != FocusMode.Af,
                onClick = {
                    dispatch(CloseFocusSelector)
                    val next = if (focus == FocusMode.Mf || !mfSupported) FocusMode.Af else FocusMode.Mf
                    dispatch(SetFocusMode(next))
                    onSelectRulers(if (next == FocusMode.Mf) RulerPanel.Focus else RulerPanel.Exposure)
                },
                onHold = {
                    if (focus == FocusMode.Af && canLockAf) {
                        dispatch(CloseFocusSelector)
                        dispatch(SetFocusMode(FocusMode.AfLock))
                        onSelectRulers(RulerPanel.Exposure)
                    }
                },
                holdLabel = if (focus == FocusMode.Af && canLockAf) "Lock autofocus" else null,
                doubleTapLabel = "Autofocus",
                onDoubleTap = {
                    dispatch(CloseFocusSelector)
                    dispatch(SetFocusMode(FocusMode.Af))
                    onSelectRulers(RulerPanel.Exposure)
                }
            ) {
                val label = when (focus) {
                    FocusMode.Af -> "AF"
                    FocusMode.AfLock -> "AF-L"
                    FocusMode.Mf -> "MF"
                }
                CaptureText(
                    label, if (focus == FocusMode.Af) mutedLabel else CaptureColors.Accent, state.orientation,
                    overPreview = overlay
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().height(CaptureDimens.ExposureControlHeight)
                .padding(start = if (rulers == RulerPanel.Exposure) 12.dp else 0.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (rulers != RulerPanel.Exposure) {
                Box(Modifier.width(PlateSide), contentAlignment = Alignment.Center) {
                    CaptureButton(
                        tag = CaptureTestTags.panelItem("exposure_rulers"),
                        description = "Return to exposure sliders",
                        modifier = Modifier.size(UtilitySize).background(TileColor, UtilityShape),
                        onClick = { onSelectRulers(RulerPanel.Exposure) }
                    ) { CaptureText("EXP", orientation = state.orientation, size = 10) }
                }
            }
            Box(Modifier.weight(1f)) {
                when (rulers) {
                    RulerPanel.Exposure -> ExposureArea(state, dispatch)
                    RulerPanel.Focus -> MfExposureScrub(state, dispatch, Modifier.fillMaxWidth())
                    RulerPanel.WhiteBalance -> Row(
                        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WhiteBalanceTemperatureRail(state, dispatch, Modifier.weight(1f))
                        WhiteBalanceTintRail(state, dispatch, Modifier.weight(1f))
                    }
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(PlateBoxHeight + FooterHeight - FooterOverlap)) {
            Box(Modifier.fillMaxWidth().height(PlateBoxHeight)) {
                val plateLayout = if (photo) PlateLayout.Photo else PlateLayout.Video
                PlateDividers(plateLayout)
                @Composable
                fun ActionButton(action: PlateAction, modifier: Modifier) {
                    when (action) {
                        PlateAction.ExposureMode -> {
                            val modes = ExposureCycle.filter(state.capabilities.supportedExposureModes::contains)
                            val current = state.exposureControl.mode
                            fun chooseMode(mode: ExposureMode) {
                                dispatch(SetExposureMode(mode))
                                onSelectRulers(RulerPanel.Exposure)
                            }
                            CaptureButton(
                                tag = CaptureTestTags.EXPOSURE_MODE_BUTTON,
                                description = "Exposure mode: " + when (current) {
                                    ExposureMode.Auto -> "Auto"
                                    ExposureMode.Manual -> "Manual"
                                    ExposureMode.ShutterPriority -> "Shutter priority"
                                    ExposureMode.IsoPriority -> "ISO priority"
                                },
                                modifier = modifier,
                                onClick = { chooseMode(modes[(modes.indexOf(current) + 1) % modes.size]) },
                                onHold = if (ExposureMode.Manual in modes) ({ chooseMode(ExposureMode.Manual) }) else null,
                                holdLabel = "Manual exposure"
                            ) {
                                CaptureText(
                                    current.shortLabel, Color.White, state.orientation, overPreview = overlay,
                                    glow = if (current != ExposureMode.Auto) PlateAccent else null
                                )
                            }
                        }
                        PlateAction.ViewfinderControls -> CaptureButton(
                            tag = CaptureTestTags.VIEWFINDER_CONTROLS,
                            description = "Viewfinder controls",
                            active = showViewfinderControls,
                            role = Role.Switch,
                            modifier = modifier,
                            onClick = onToggleViewfinderControls
                        ) {
                            val icon = Modifier.uprightInLandscape(state.orientation)
                            PlateGlowBox(showViewfinderControls) { glowTint ->
                                val tint = glowTint ?: if (showViewfinderControls) PlateAccent else mutedLabel
                                if (overlay && glowTint == null) {
                                    ContrastIcon(Icons.Outlined.Tune, tint, 21.dp, icon)
                                } else {
                                    Icon(Icons.Outlined.Tune, null, icon.size(21.dp), tint = tint)
                                }
                            }
                        }
                        PlateAction.Multiframe -> MultiframeAction(state, dispatch, onOpenMultiframeSettings, modifier)
                        PlateAction.FilmSim -> FilmSimAction(state, dispatch, onOpenFilmSimSettings, modifier)
                        PlateAction.VideoResolution -> {
                            val resolution = state.videoResolution.label
                            CaptureButton(
                                tag = CaptureTestTags.VIDEO_RESOLUTION,
                                description = "Video resolution $resolution",
                                enabled = !videoLocked,
                                modifier = modifier,
                                onClick = { dispatch(CycleVideoResolution) }
                            ) {
                                CaptureText(
                                    resolution, if (videoLocked) mutedLabel else LabelColor, state.orientation,
                                    size = 11, maxLines = 2, overPreview = overlay
                                )
                            }
                        }
                        PlateAction.VideoFps -> CaptureButton(
                            tag = CaptureTestTags.VIDEO_FPS,
                            description = "Video frame rate ${state.videoFps} fps",
                            enabled = !videoLocked,
                            modifier = modifier,
                            onClick = { dispatch(CycleVideoFps) }
                        ) {
                            CaptureText(
                                "${state.videoFps} FPS", if (videoLocked) mutedLabel else LabelColor,
                                state.orientation, size = 11, overPreview = overlay
                            )
                        }
                    }
                }
                Row(
                    Modifier.align(Alignment.Center).fillMaxHeight().width(PlateWidth - PlateMargin * 2),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val actionModifier = Modifier.fillMaxWidth().height(PlateActionHeight)
                    // A side with one action leaves the Row to centre it; with two they stack around the divider.
                    Column(Modifier.width(PlateSlot), verticalArrangement = Arrangement.spacedBy(PlateRowGap)) {
                        plateLayout.left.forEach { ActionButton(it, actionModifier) }
                    }
                    Box(Modifier.width(PlateCenter), contentAlignment = Alignment.Center) {
                        if (photo) {
                            Shutter(dispatch, Modifier, state.selfTimerRemainingMs != null, state.longExposure)
                        } else {
                            VideoRecordButton(
                                videoControls, state.orientation, onToggleVideoRecording,
                                countingDown = state.selfTimerRemainingMs != null
                            )
                        }
                    }
                    Column(Modifier.width(PlateSlot), verticalArrangement = Arrangement.spacedBy(PlateRowGap)) {
                        plateLayout.right.forEach { ActionButton(it, actionModifier) }
                    }
                }
            }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(FooterHeight)) {
                Box(Modifier.align(Alignment.CenterStart).width(PlateSide), contentAlignment = Alignment.Center) {
                    Thumbnail(
                        state, latestImageUri, onOpenLatestImage, Modifier,
                        onLongClick = onOpenRenderer,
                        enabled = !videoLocked
                    )
                }
                Row(
                    Modifier.align(Alignment.Center).testTag(CaptureTestTags.MODE_SELECTOR),
                    horizontalArrangement = Arrangement.spacedBy(ModeButtonGap)
                ) {
                    CaptureMode.entries.forEach { mode ->
                        val active = state.captureMode == mode
                        CaptureButton(
                            tag = CaptureTestTags.captureMode(mode.name),
                            description = "${mode.name} mode",
                            active = active,
                            role = Role.Tab,
                            enabled = !videoLocked,
                            modifier = Modifier.width(ModeButtonWidth).fillMaxHeight(),
                            onClick = { if (!active) dispatch(SetCaptureMode(mode)) }
                        ) {
                            CaptureText(
                                mode.name, if (active) LabelColor else mutedLabel, Orientation.Portrait,
                                overPreview = overlay
                            )
                            if (active) {
                                Box(
                                    Modifier.align(Alignment.Center).offset(y = 10.dp)
                                        .size(width = 6.dp, height = 1.dp).background(CaptureColors.Accent)
                                )
                            }
                        }
                    }
                }
                // Two separate full-size buttons that mirror the two gestures: ^ opens the Look drawer (the
                // swipe-up), v opens the quick controls (the pull-down).
                Row(Modifier.align(Alignment.CenterEnd).padding(end = 6.dp)) {
                    DrawerChevron(CaptureTestTags.LOOK_OPEN, "Look controls", up = true, enabled = !videoLocked, onClick = onOpenLook)
                    DrawerChevron(CaptureTestTags.QUICK_CONTROLS_OPEN, "Quick controls", up = false, enabled = true, onClick = onOpenQuickControls)
                }
            }
        }
    }
}

/** A bare chevron with a generous touch target: no box, so it stays quiet next to the Photo/Video selector. */
@Composable
private fun DrawerChevron(tag: String, description: String, up: Boolean, enabled: Boolean, onClick: () -> Unit) {
    CaptureButton(
        tag = tag,
        description = description,
        enabled = enabled,
        modifier = Modifier.size(width = 44.dp, height = 48.dp),
        onClick = onClick
    ) {
        Canvas(Modifier.size(width = 16.dp, height = 9.dp)) {
            val stroke = 1.8.dp.toPx()
            val tip = if (up) 0f else size.height
            val base = if (up) size.height else 0f
            drawLine(DrawerChevronColor, Offset(0f, base), Offset(size.width / 2f, tip), stroke, StrokeCap.Round)
            drawLine(DrawerChevronColor, Offset(size.width / 2f, tip), Offset(size.width, base), stroke, StrokeCap.Round)
        }
    }
}

private val DrawerChevronColor = Color(0xFFB9BCBE)

/** What a plate slot can hold. */
internal enum class PlateAction { ExposureMode, ViewfinderControls, Multiframe, FilmSim, VideoResolution, VideoFps }

/**
 * Which actions sit on each side of the shutter, top to bottom: one or two per side (the plan is for the user to
 * assign them). Two on both sides is the default; a side with one centres its button, drops its divider and shows a vertical bar instead of corners.
 */
internal data class PlateLayout(val left: List<PlateAction>, val right: List<PlateAction>) {
    init {
        require(left.size in 1..2 && right.size in 1..2) { "A plate side holds one or two actions" }
    }

    companion object {
        val Photo = PlateLayout(
            listOf(PlateAction.ExposureMode, PlateAction.ViewfinderControls),
            listOf(PlateAction.Multiframe, PlateAction.FilmSim)
        )
        val Video = PlateLayout(
            listOf(PlateAction.ExposureMode, PlateAction.ViewfinderControls),
            listOf(PlateAction.VideoResolution, PlateAction.VideoFps)
        )
    }
}

/** The faded divider between the rows of a two-button side; an active action glows its own label instead. */
@Composable
private fun PlateDividers(layout: PlateLayout) {
    Canvas(Modifier.fillMaxSize()) { drawPlateDividers(layout) }
}

internal fun DrawScope.drawPlateDividers(layout: PlateLayout) {
    val left = size.width / 2f - PlateWidth.toPx() / 2f
    val right = size.width / 2f + PlateWidth.toPx() / 2f

    val centerLeft = size.width / 2f - PlateCenter.toPx() / 2f
    val centerRight = size.width / 2f + PlateCenter.toPx() / 2f
    val midY = size.height / 2f
    val dividerInset = 8.dp.toPx()
    fun divider(from: Float, to: Float) {
        if (to <= from) return
        val line = Brush.horizontalGradient(
            0f to Color.Transparent, .3f to Color.White.copy(alpha = .15f),
            .7f to Color.White.copy(alpha = .15f), 1f to Color.Transparent, startX = from, endX = to
        )
        drawLine(line, Offset(from, midY), Offset(to, midY), .8.dp.toPx())
    }
    if (layout.left.size == 2) divider(left + PlateMargin.toPx() + dividerInset, centerLeft - dividerInset / 2f)
    if (layout.right.size == 2) divider(centerRight + dividerInset / 2f, right - PlateMargin.toPx() - dividerInset)
}
