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
private val FooterHeight = 48.dp
private val FooterOverlap = 12.dp
private val PlateSide = 54.dp
internal val PrototypeShutterDiameter = 72.dp
internal val PrototypeShutterTouchSize = 80.dp
private val ModeButtonWidth = 48.dp
private val ModeButtonGap = 10.dp
private val PlateCenter = ModeButtonWidth * 2 + ModeButtonGap
private val PreviewLabelMuted = Color(0xFFD1D3D4)
internal val PrototypeUtilitySize = 34.dp
internal val PrototypeUtilityCorner = 9.dp
internal val PrototypeUtilityShape = RoundedCornerShape(PrototypeUtilityCorner)
internal val PrototypeControlsHeight = CameraRowHeight + CaptureDimens.ExposureControlHeight + PlateHeight + FooterHeight - FooterOverlap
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

        Box(Modifier.fillMaxWidth().height(PlateHeight + FooterHeight - FooterOverlap)) {
            Box(Modifier.fillMaxWidth().height(PlateHeight)) {
                PrototypeBrackets(
                    manualExposure = state.exposureControl.mode != ExposureMode.Auto,
                    viewfinderControls = showViewfinderControls,
                    multiframe = photo && state.experimentalMultiframeEnabled,
                    film = photo && state.filmSimEnabled
                )
                Row(Modifier.fillMaxSize().padding(horizontal = PlateSide), verticalAlignment = Alignment.CenterVertically) {
                    val actionModifier = Modifier.fillMaxWidth().height(PlateActionHeight)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PlateRowGap)) {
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
                            modifier = actionModifier,
                            onClick = { chooseMode(modes[(modes.indexOf(current) + 1) % modes.size]) },
                            onHold = if (ExposureMode.Manual in modes) ({ chooseMode(ExposureMode.Manual) }) else null,
                            holdLabel = "Manual exposure"
                        ) { PrototypeText(current.shortLabel, Color.White, state.orientation, overPreview = overlay) }
                        PrototypeButton(
                            tag = CaptureTestTags.PROTOTYPE_VIEWFINDER_CONTROLS,
                            description = "Viewfinder controls",
                            active = showViewfinderControls,
                            role = Role.Switch,
                            modifier = actionModifier,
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
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PlateRowGap)) {
                        if (photo) {
                            MultiframeAction(state, dispatch, onOpenMultiframeSettings, actionModifier)
                            FilmSimAction(state, dispatch, onOpenFilmSimSettings, actionModifier)
                        } else {
                            val color = if (videoLocked) mutedLabel else PrototypeTextColor
                            val resolution = state.videoResolution.label
                            PrototypeButton(
                                tag = CaptureTestTags.VIDEO_RESOLUTION,
                                description = "Video resolution $resolution",
                                enabled = !videoLocked,
                                modifier = actionModifier,
                                onClick = { dispatch(CycleVideoResolution) }
                            ) {
                                PrototypeText(resolution, color, state.orientation, size = 11, maxLines = 2, overPreview = overlay)
                            }
                            PrototypeButton(
                                tag = CaptureTestTags.VIDEO_FPS,
                                description = "Video frame rate ${state.videoFps} fps",
                                enabled = !videoLocked,
                                modifier = actionModifier,
                                onClick = { dispatch(CycleVideoFps) }
                            ) {
                                PrototypeText("${state.videoFps} FPS", color, state.orientation, size = 11, overPreview = overlay)
                            }
                        }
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
                                mode.name, if (active) PrototypeTextColor else mutedLabel, state.orientation,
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
                Box(Modifier.align(Alignment.CenterEnd).width(PlateSide), contentAlignment = Alignment.Center) {
                    PrototypeButton(
                        tag = CaptureTestTags.PROTOTYPE_QUICK,
                        description = "Quick controls",
                        modifier = Modifier.size(48.dp),
                        onClick = onOpenQuickControls
                    ) {
                        Box(
                            Modifier.size(PrototypeUtilitySize).background(Color(0xFF111314), PrototypeUtilityShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(Modifier.size(14.dp)) {
                                val tile = (size.width - 3.dp.toPx()) / 2
                                for (row in 0..1) {
                                    for (column in 0..1) {
                                        drawRoundRect(
                                            PrototypeMuted, Offset(column * (size.width - tile), row * (size.height - tile)),
                                            Size(tile, tile), CornerRadius(1.dp.toPx())
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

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
            orientation = state.orientation,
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
                active -> Color.White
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
                    state.orientation,
                    Modifier.padding(horizontal = 8.dp),
                    size = 15,
                    overPreview = overPreview,
                    emphasized = active
                )
                if (active) Canvas(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).size(9.dp, 5.dp)) {
                    val path = Path().apply {
                        moveTo(0f, if (pickerOpen) size.height else 0f)
                        lineTo(size.width / 2f, if (pickerOpen) 0f else size.height)
                        lineTo(size.width, if (pickerOpen) size.height else 0f)
                        close()
                    }
                    if (overPreview) drawPath(path, Color.Black.copy(alpha = .75f), style = Stroke(1.2.dp.toPx()))
                    drawPath(path, CaptureColors.Accent)
                }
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
                            active -> Color.White
                            overPreview -> PreviewLabelMuted
                            else -> PrototypeMuted
                        },
                        orientation, Modifier.padding(horizontal = 5.dp), size = 15,
                        overPreview = overPreview, emphasized = active
                    )
                    if (active) Box(
                        Modifier.align(Alignment.BottomCenter).padding(bottom = 7.dp)
                            .size(width = 12.dp, height = 2.dp).background(CaptureColors.Accent)
                    )
                }
            }
        }
    }
}

@Composable
private fun PrototypeBrackets(
    manualExposure: Boolean,
    viewfinderControls: Boolean,
    multiframe: Boolean,
    film: Boolean
) {
    Canvas(Modifier.fillMaxSize()) {
        val left = (PlateSide + 3.dp).toPx()
        val reach = ((size.width - PlateCenter.toPx()) / 2f - left).coerceAtLeast(0f)
        val radius = minOf(22.dp.toPx(), reach)
        val top = 9.dp.toPx()
        val bottom = size.height - top
        val stroke = Stroke(width = .9.dp.toPx(), cap = StrokeCap.Round)
        val neutral = CaptureColors.ActionBracket.copy(alpha = .83f)
        val faded = CaptureColors.ActionBracket.copy(alpha = .25f)
        val active = CaptureColors.Accent.copy(alpha = .9f)
        fun corner(x: Float, direction: Float, y: Float, towardCenter: Float, selected: Boolean) {
            val path = Path().apply {
                moveTo(x, size.height / 2 - towardCenter * 12.dp.toPx())
                lineTo(x, y + towardCenter * radius)
                quadraticTo(x, y, x + direction * radius, y)
                lineTo(x + direction * reach, y)
            }
            val gradient = Brush.horizontalGradient(
                0f to if (selected) active else neutral,
                .22f to if (selected) active else neutral,
                .88f to faded,
                startX = x, endX = x + direction * reach
            )
            drawPath(path, gradient, style = stroke)
        }
        if (reach > 0f) {
            corner(left, 1f, top, 1f, manualExposure)
            corner(left, 1f, bottom, -1f, viewfinderControls)
            corner(size.width - left, -1f, top, 1f, multiframe)
            corner(size.width - left, -1f, bottom, -1f, film)
        }
    }
}
