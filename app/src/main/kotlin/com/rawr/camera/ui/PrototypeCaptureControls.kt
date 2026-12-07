package com.rawr.camera.ui

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rawr.camera.architecture.*
import com.rawr.camera.model.*
import com.rawr.camera.ui.icons.Icons
import com.rawr.camera.ui.icons.outlined.Tune
import kotlinx.coroutines.flow.first

private val CameraRowHeight = 48.dp
private val PlateActionHeight = 46.dp
private val PlateRowGap = 8.dp
private val PlateHeight = PlateActionHeight * 2 + PlateRowGap
/** Room above and below the buttons so the plate's corners frame the labels instead of running along them. */
private val PlateBleed = 6.dp
private val PlateBoxHeight = PlateHeight + PlateBleed * 2
private val FooterHeight = 48.dp
private val FooterOverlap = 12.dp
private val PlateSide = 54.dp
internal val PrototypeShutterDiameter = 72.dp
internal val PrototypeShutterTouchSize = 80.dp
private val ModeButtonWidth = 48.dp
private val ModeButtonGap = 10.dp
/** The plate hugs the shutter: a fixed slot per side and a centre just wider than the shutter's touch area. */
private val PlateSlot = 60.dp
private val PlateCenter = 90.dp
/** Clearance between a slot's label and the plate's glowing corners. */
private val PlateMargin = 16.dp
/** Keeps the corners (and their glow) clear of the rulers above and the mode row below. */
private val PlateVerticalInset = 12.dp
private val PlateWidth = PlateSlot * 2 + PlateCenter + PlateMargin * 2
private val PreviewLabelMuted = Color(0xFFD1D3D4)
internal val PrototypeUtilitySize = 34.dp
internal val PrototypeUtilityCorner = 9.dp
internal val PrototypeUtilityShape = RoundedCornerShape(PrototypeUtilityCorner)
internal val PrototypeControlsHeight = CameraRowHeight + CaptureDimens.ExposureControlHeight + PlateBoxHeight + FooterHeight - FooterOverlap
internal val PrototypeLabelStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Medium,
    fontSize = 12.sp,
    letterSpacing = .45.sp,
    fontFeatureSettings = "tnum"
)

internal enum class PrototypeRulerPanel { Exposure, Focus, WhiteBalance }

private val ExposureCycle = listOf(
    ExposureMode.Auto,
    ExposureMode.ShutterPriority,
    ExposureMode.IsoPriority,
    ExposureMode.Manual
)

@Composable
internal fun PrototypeCaptureControls(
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
    selectedRulers: PrototypeRulerPanel,
    onSelectRulers: (PrototypeRulerPanel) -> Unit,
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
    val mutedLabel = if (overlay) PreviewLabelMuted else PrototypeMuted
    val rulers = when (selectedRulers) {
        PrototypeRulerPanel.Focus -> if (state.focus.mode == FocusMode.Mf) selectedRulers else PrototypeRulerPanel.Exposure
        PrototypeRulerPanel.WhiteBalance -> if (state.whiteBalanceMode == WhiteBalanceMode.ManualTempTint) {
            selectedRulers
        } else {
            PrototypeRulerPanel.Exposure
        }
        PrototypeRulerPanel.Exposure -> selectedRulers
    }
    // A preset picked in the palette uses the same ruler row as a long press on WB.
    LaunchedEffect(state.whiteBalanceMode) {
        if (state.whiteBalanceMode == WhiteBalanceMode.ManualTempTint) onSelectRulers(PrototypeRulerPanel.WhiteBalance)
    }
    LaunchedEffect(state.focus.mode) {
        if (state.focus.mode == FocusMode.Mf) onSelectRulers(PrototypeRulerPanel.Focus)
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
            PrototypeButton(
                tag = CaptureTestTags.PROTOTYPE_WB,
                description = "White balance: ${state.whiteBalanceMode.label}",
                modifier = Modifier.size(48.dp),
                onClick = onOpenWhiteBalance,
                onHold = if (state.capabilities.manualWhiteBalanceSupported) ({
                    dispatch(CloseTopBarPanels)
                    dispatch(SetWhiteBalanceMode(WhiteBalanceMode.ManualTempTint))
                    onSelectRulers(PrototypeRulerPanel.WhiteBalance)
                }) else null,
                holdLabel = "Manual white balance",
                doubleTapLabel = "Auto white balance",
                onDoubleTap = {
                    dispatch(CloseTopBarPanels)
                    dispatch(SetWhiteBalanceMode(WhiteBalanceMode.Auto))
                    onSelectRulers(PrototypeRulerPanel.Exposure)
                }
            ) {
                PrototypeText(
                    wbLabel, if (manualWb) CaptureColors.Accent else mutedLabel, state.orientation, overPreview = overlay
                )
            }
            PrototypeLensRail(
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
            PrototypeButton(
                tag = CaptureTestTags.PROTOTYPE_FOCUS,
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
                    onSelectRulers(if (next == FocusMode.Mf) PrototypeRulerPanel.Focus else PrototypeRulerPanel.Exposure)
                },
                onHold = {
                    if (focus == FocusMode.Af && canLockAf) {
                        dispatch(CloseFocusSelector)
                        dispatch(SetFocusMode(FocusMode.AfLock))
                        onSelectRulers(PrototypeRulerPanel.Exposure)
                    }
                },
                holdLabel = if (focus == FocusMode.Af && canLockAf) "Lock autofocus" else null,
                doubleTapLabel = "Autofocus",
                onDoubleTap = {
                    dispatch(CloseFocusSelector)
                    dispatch(SetFocusMode(FocusMode.Af))
                    onSelectRulers(PrototypeRulerPanel.Exposure)
                }
            ) {
                val label = when (focus) {
                    FocusMode.Af -> "AF"
                    FocusMode.AfLock -> "AF-L"
                    FocusMode.Mf -> "MF"
                }
                PrototypeText(
                    label, if (focus == FocusMode.Af) mutedLabel else CaptureColors.Accent, state.orientation,
                    overPreview = overlay
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().height(CaptureDimens.ExposureControlHeight)
                .padding(start = if (rulers == PrototypeRulerPanel.Exposure) 12.dp else 0.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (rulers != PrototypeRulerPanel.Exposure) {
                Box(Modifier.width(PlateSide), contentAlignment = Alignment.Center) {
                    PrototypeButton(
                        tag = CaptureTestTags.prototypePanelItem("exposure_rulers"),
                        description = "Return to exposure sliders",
                        modifier = Modifier.size(PrototypeUtilitySize).background(PrototypeTile, PrototypeUtilityShape),
                        onClick = { onSelectRulers(PrototypeRulerPanel.Exposure) }
                    ) { PrototypeText("EXP", orientation = state.orientation, size = 10) }
                }
            }
            Box(Modifier.weight(1f)) {
                when (rulers) {
                    PrototypeRulerPanel.Exposure -> ExposureArea(state, dispatch)
                    PrototypeRulerPanel.Focus -> MfExposureScrub(state, dispatch, Modifier.fillMaxWidth(), prototype = true)
                    PrototypeRulerPanel.WhiteBalance -> Row(
                        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WhiteBalanceTemperatureRail(state, dispatch, Modifier.weight(1f), prototype = true)
                        WhiteBalanceTintRail(state, dispatch, Modifier.weight(1f), prototype = true)
                    }
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(PlateBoxHeight + FooterHeight - FooterOverlap)) {
            Box(Modifier.fillMaxWidth().height(PlateBoxHeight)) {
                val plateLayout = if (photo) PlateLayout.Photo else PlateLayout.Video
                val lit = { action: PlateAction ->
                    when (action) {
                        PlateAction.ExposureMode -> state.exposureControl.mode != ExposureMode.Auto
                        PlateAction.ViewfinderControls -> showViewfinderControls
                        PlateAction.Multiframe -> photo && state.experimentalMultiframeEnabled
                        PlateAction.FilmSim -> photo && state.filmSimEnabled
                        PlateAction.VideoResolution, PlateAction.VideoFps -> false
                    }
                }
                PrototypePlate(plateLayout, plateLayout.left.map(lit), plateLayout.right.map(lit))
                @Composable
                fun ActionButton(action: PlateAction, modifier: Modifier) {
                    when (action) {
                        PlateAction.ExposureMode -> {
                            val modes = ExposureCycle.filter(state.capabilities.supportedExposureModes::contains)
                            val current = state.exposureControl.mode
                            fun chooseMode(mode: ExposureMode) {
                                dispatch(SetExposureMode(mode))
                                onSelectRulers(PrototypeRulerPanel.Exposure)
                            }
                            PrototypeButton(
                                tag = CaptureTestTags.PROTOTYPE_EXPOSURE,
                                description = "Exposure mode: " + when (current) {
                                    ExposureMode.Auto -> "Auto"
                                    ExposureMode.Manual -> "Manual"
                                    ExposureMode.ShutterPriority -> "Shutter priority"
                                    ExposureMode.IsoPriority -> "ISO priority"
                                },
                                modifier = modifier.plateGlow(current != ExposureMode.Auto),
                                onClick = { chooseMode(modes[(modes.indexOf(current) + 1) % modes.size]) },
                                onHold = if (ExposureMode.Manual in modes) ({ chooseMode(ExposureMode.Manual) }) else null,
                                holdLabel = "Manual exposure"
                            ) {
                                PrototypeText(
                                    current.shortLabel, Color.White, state.orientation, overPreview = overlay,
                                    glow = if (current != ExposureMode.Auto) PlateAccent else null
                                )
                            }
                        }
                        PlateAction.ViewfinderControls -> PrototypeButton(
                            tag = CaptureTestTags.PROTOTYPE_VIEWFINDER_CONTROLS,
                            description = "Viewfinder controls",
                            active = showViewfinderControls,
                            role = Role.Switch,
                            modifier = modifier.plateGlow(showViewfinderControls),
                            onClick = onToggleViewfinderControls
                        ) {
                            val icon = Modifier.uprightInLandscape(state.orientation)
                            val tint = if (showViewfinderControls) CaptureColors.Accent else mutedLabel
                            if (overlay) {
                                ContrastIcon(Icons.Outlined.Tune, tint, 21.dp, icon)
                            } else {
                                Icon(Icons.Outlined.Tune, null, icon.size(21.dp), tint = tint)
                            }
                        }
                        PlateAction.Multiframe -> MultiframeAction(state, dispatch, onOpenMultiframeSettings, modifier)
                        PlateAction.FilmSim -> FilmSimAction(state, dispatch, onOpenFilmSimSettings, modifier)
                        PlateAction.VideoResolution -> {
                            val resolution = state.videoResolution.label
                            PrototypeButton(
                                tag = CaptureTestTags.VIDEO_RESOLUTION,
                                description = "Video resolution $resolution",
                                enabled = !videoLocked,
                                modifier = modifier,
                                onClick = { dispatch(CycleVideoResolution) }
                            ) {
                                PrototypeText(
                                    resolution, if (videoLocked) mutedLabel else PrototypeTextColor, state.orientation,
                                    size = 11, maxLines = 2, overPreview = overlay
                                )
                            }
                        }
                        PlateAction.VideoFps -> PrototypeButton(
                            tag = CaptureTestTags.VIDEO_FPS,
                            description = "Video frame rate ${state.videoFps} fps",
                            enabled = !videoLocked,
                            modifier = modifier,
                            onClick = { dispatch(CycleVideoFps) }
                        ) {
                            PrototypeText(
                                "${state.videoFps} FPS", if (videoLocked) mutedLabel else PrototypeTextColor,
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
                            Shutter(
                                dispatch, Modifier, state.selfTimerRemainingMs != null, state.longExposure,
                                prototype = true
                            )
                        } else {
                            VideoRecordButton(
                                videoControls, state.orientation, onToggleVideoRecording,
                                countingDown = state.selfTimerRemainingMs != null,
                                prototype = true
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
                        prototype = true,
                        enabled = !videoLocked
                    )
                }
                Row(
                    Modifier.align(Alignment.Center).testTag(CaptureTestTags.MODE_SELECTOR),
                    horizontalArrangement = Arrangement.spacedBy(ModeButtonGap)
                ) {
                    CaptureMode.entries.forEach { mode ->
                        val active = state.captureMode == mode
                        PrototypeButton(
                            tag = CaptureTestTags.captureMode(mode.name),
                            description = "${mode.name} mode",
                            active = active,
                            role = Role.Tab,
                            enabled = !videoLocked,
                            modifier = Modifier.width(ModeButtonWidth).fillMaxHeight(),
                            onClick = { if (!active) dispatch(SetCaptureMode(mode)) }
                        ) {
                            PrototypeText(
                                mode.name, if (active) PrototypeTextColor else mutedLabel, Orientation.Portrait,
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
                    DrawerChevron(CaptureTestTags.PROTOTYPE_LOOK_OPEN, "Look controls", up = true, enabled = !videoLocked, onClick = onOpenLook)
                    DrawerChevron(CaptureTestTags.PROTOTYPE_QUICK, "Quick controls", up = false, enabled = true, onClick = onOpenQuickControls)
                }
            }
        }
    }
}

/** A bare chevron with a generous touch target: no box, so it stays quiet next to the Photo/Video selector. */
@Composable
private fun DrawerChevron(tag: String, description: String, up: Boolean, enabled: Boolean, onClick: () -> Unit) {
    PrototypeButton(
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

private val TrailingNormal = Regex("""^(\d+(?:\.\d+)?[x×])\s+Normal$""", RegexOption.IGNORE_CASE)
private val MagnificationX = Regex("""(?<=\d)x(?=\s|$)""", RegexOption.IGNORE_CASE)

private fun prototypeLensLabels(lenses: List<LensCapability>): Map<String, String> {
    val labels = lenses.associate { lens ->
        val compact = TrailingNormal.matchEntire(lens.displayName)?.groupValues?.get(1) ?: lens.displayName
        lens.id to compact.replace(MagnificationX, "×")
    }
    val duplicateLabels = labels.values.groupingBy(String::uppercase).eachCount()
    return lenses.associate { lens ->
        val label = labels.getValue(lens.id)
        lens.id to if (duplicateLabels[label.uppercase()] == 1) label else lens.displayName
    }
}

@Composable
private fun PrototypeLensRail(
    state: CaptureUiState,
    groups: List<PhysicalLensGroup>,
    preferredVariants: Map<String, String>,
    enabled: Boolean,
    overPreview: Boolean,
    pickerOpen: Boolean,
    onOpenPicker: () -> Unit,
    onClosePicker: () -> Unit,
    onPickVariant: (String) -> Unit,
    onSelectLens: (String) -> Unit,
    onOpenLensSettings: (String) -> Unit,
    modifier: Modifier
) {
    val profileId = state.capabilities.cameraProfileId
    val lenses = remember(groups, state.selectedLensId, profileId, preferredVariants) {
        groups.map { group -> group.representative(state.selectedLensId, profileId, preferredVariants) }
    }
    val labels = remember(lenses) { prototypeLensLabels(lenses) }
    val position = lenses.indexOfFirst { it.id == state.selectedLensId }.coerceAtLeast(0)
    val rail = rememberLazyListState(initialFirstVisibleItemIndex = position)
    val openGroup = if (pickerOpen) groups.firstOrNull { group -> group.lenses.any { it.id == state.selectedLensId } } else null
    if (openGroup != null) {
        PrototypeLensVariants(
            group = openGroup,
            selectedLensId = state.selectedLensId,
            orientation = Orientation.Portrait,
            overPreview = overPreview,
            onPick = onPickVariant,
            onClose = onClosePicker,
            modifier = modifier
        )
        return
    }
    LaunchedEffect(rail, lenses, position) {
        if (rail.layoutInfo.visibleItemsInfo.none { it.index == position }) rail.scrollToItem(position)
        val item = snapshotFlow { rail.layoutInfo.visibleItemsInfo.firstOrNull { it.index == position } }
            .first { it != null } ?: return@LaunchedEffect
        val viewport = rail.layoutInfo
        val center = (viewport.viewportStartOffset + viewport.viewportEndOffset) / 2f
        rail.animateScrollBy(item.offset + item.size / 2f - center)
    }
    LazyRow(
        state = rail,
        modifier = modifier.height(CameraRowHeight).testTag(CaptureTestTags.PROTOTYPE_LENS_RAIL)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val fadeWidth = minOf(14.dp.toPx(), size.width / 2f)
                val right = size.width - fadeWidth
                val leftFade = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), endX = fadeWidth)
                val rightFade = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = right, endX = size.width)
                val fadeArea = Size(fadeWidth, size.height)
                onDrawWithContent {
                    drawContent()
                    if (rail.canScrollBackward) drawRect(leftFade, size = fadeArea, blendMode = BlendMode.DstIn)
                    if (rail.canScrollForward) drawRect(rightFade, topLeft = Offset(right, 0f), size = fadeArea, blendMode = BlendMode.DstIn)
                }
            },
        contentPadding = PaddingValues(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
    ) {
        itemsIndexed(lenses, key = { index, _ -> groups[index].id }) { _, lens ->
            val active = lens.id == state.selectedLensId
            val tint = when {
                active -> CaptureColors.Accent
                overPreview -> PreviewLabelMuted
                else -> PrototypeMuted
            }
            PrototypeButton(
                tag = CaptureTestTags.lens(lens.id),
                description = "Lens ${lens.displayName}",
                active = active,
                stateLabel = if (active && pickerOpen) "Picker open" else null,
                role = Role.RadioButton,
                enabled = enabled,
                modifier = Modifier.widthIn(min = 48.dp, max = 170.dp).height(CameraRowHeight),
                onClick = { if (active) onOpenPicker() else onSelectLens(lens.id) },
                onHold = { onOpenLensSettings(lens.id) },
                holdLabel = "Lens settings"
            ) {
                PrototypeText(
                    labels.getValue(lens.id),
                    tint,
                    Orientation.Portrait,
                    Modifier.padding(horizontal = 8.dp),
                    size = 15,
                    overPreview = overPreview,
                    emphasized = active
                )
            }
        }
    }
}

/** Replaces the lens rail while open: the group label (tap to go back) and that group's variants. */
@Composable
private fun PrototypeLensVariants(
    group: PhysicalLensGroup,
    selectedLensId: String,
    orientation: Orientation,
    overPreview: Boolean,
    onPick: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier
) {
    Row(
        modifier.height(CameraRowHeight).testTag(CaptureTestTags.PROTOTYPE_LENS_PICKER),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        PrototypeButton(
            tag = CaptureTestTags.prototypePanelItem("lens_group_close"),
            description = "Close ${group.label} lens variants",
            modifier = Modifier.height(CameraRowHeight).widthIn(min = 48.dp),
            onClick = onClose
        ) {
            PrototypeText(
                "‹ ${group.label}",
                if (overPreview) PreviewLabelMuted else PrototypeMuted,
                orientation, Modifier.padding(horizontal = 6.dp), size = 12, overPreview = overPreview
            )
        }
        Box(
            Modifier.size(width = 1.dp, height = 18.dp)
                .background(if (overPreview) PreviewLabelMuted.copy(alpha = .5f) else PrototypeMuted.copy(alpha = .4f))
        )
        val variants = rememberLazyListState()
        // Only scroll when the variants overflow; short groups stay centred and fully visible.
        LaunchedEffect(variants, group) {
            snapshotFlow { variants.canScrollForward || variants.canScrollBackward }.first { it }
            variants.scrollToItem(group.lenses.indexOfFirst { it.id == selectedLensId }.coerceAtLeast(0))
        }
        LazyRow(
            Modifier.weight(1f).height(CameraRowHeight),
            state = variants,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
        ) {
            items(group.lenses, key = { it.id }) { lens ->
                val active = lens.id == selectedLensId
                PrototypeButton(
                    tag = CaptureTestTags.prototypePanelItem("lens_option_${lens.id}"),
                    description = "Lens ${lens.displayName}",
                    active = active,
                    role = Role.RadioButton,
                    modifier = Modifier.widthIn(min = 48.dp).height(CameraRowHeight),
                    onClick = { onPick(lens.id) }
                ) {
                    PrototypeText(
                        lens.displayName,
                        when {
                            active -> CaptureColors.Accent
                            overPreview -> PreviewLabelMuted
                            else -> PrototypeMuted
                        },
                        orientation, Modifier.padding(horizontal = 5.dp), size = 15,
                        overPreview = overPreview, emphasized = active
                    )
                }
            }
        }
    }
}

/** Half the length of the vertical bar that marks a single-button side. */
private val SideBarHalfLength = 12.dp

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

/**
 * The frame around the shutter and its actions: accent corners (glowing when their action is on) and a faded
 * divider between the rows of a two-button side. [litLeft]/[litRight] are per action, in [PlateLayout] order.
 */
@Composable
private fun PrototypePlate(layout: PlateLayout, litLeft: List<Boolean>, litRight: List<Boolean>) {
    Canvas(Modifier.fillMaxSize()) { drawPrototypePlate(layout, litLeft, litRight) }
}

internal fun DrawScope.drawPrototypePlate(layout: PlateLayout, litLeft: List<Boolean>, litRight: List<Boolean>) {
    val left = size.width / 2f - PlateWidth.toPx() / 2f
    val right = size.width / 2f + PlateWidth.toPx() / 2f
    val top = PlateVerticalInset.toPx()
    val bottom = size.height - top
    val cut = 8.dp.toPx()
    val lead = 5.dp.toPx()
    val width = 1.5.dp.toPx()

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

    fun side(lit: List<Boolean>, edge: Float, topCorner: PlateCorner, bottomCorner: PlateCorner) {
        if (lit.size == 1) {
            drawSideAccent(edge, midY - SideBarHalfLength.toPx(), midY + SideBarHalfLength.toPx(), width, lit.single())
        } else {
            drawChamferAccent(topCorner, left, top, right, bottom, cut, lead, width, lit.first())
            drawChamferAccent(bottomCorner, left, top, right, bottom, cut, lead, width, lit.last())
        }
    }
    side(litLeft, left, PlateCorner.TopLeft, PlateCorner.BottomLeft)
    side(litRight, right, PlateCorner.TopRight, PlateCorner.BottomRight)
}
