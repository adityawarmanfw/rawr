package com.rawr.camera.ui.controls

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import com.rawr.camera.architecture.*
import com.rawr.camera.model.*
import com.rawr.camera.ui.CaptureButton
import com.rawr.camera.ui.CaptureDimens
import com.rawr.camera.ui.CaptureTestTags
import com.rawr.camera.ui.CaptureText
import com.rawr.camera.ui.LabelColor
import com.rawr.camera.ui.TileColor

internal val CameraRowHeight = 48.dp
internal val ClusterSlotHeight = 46.dp
private val ClusterRowGap = 8.dp
private val ClusterHeight = ClusterSlotHeight * 2 + ClusterRowGap
/** Room above and below the buttons so the cluster's corners frame the labels instead of running along them. */
private val ClusterBleed = 6.dp
private val ClusterBoxHeight = ClusterHeight + ClusterBleed * 2
private val FooterHeight = 48.dp
private val FooterOverlap = 12.dp
private val SideColumnWidth = 54.dp
internal val ShutterDiameter = 72.dp
internal val ShutterTouchSize = 80.dp
private val ModeButtonWidth = 48.dp
private val ModeButtonGap = 10.dp
/** The shutter cluster hugs the shutter: a fixed slot per side and a centre just wider than the shutter's touch area. */
private val ClusterSlotWidth = 60.dp
private val ClusterCenter = 90.dp
/** Horizontal clearance between a slot's label and the cluster's edge. */
private val ClusterMargin = 16.dp
private val ClusterWidth = ClusterSlotWidth * 2 + ClusterCenter + ClusterMargin * 2
internal val PreviewLabelMuted = Color(0xFFD1D3D4)
internal val UtilitySize = 34.dp
internal val UtilityCorner = 9.dp
internal val UtilityShape = RoundedCornerShape(UtilityCorner)
internal val ControlTrayHeight = CameraRowHeight + CaptureDimens.ExposureControlHeight + ClusterBoxHeight + FooterHeight - FooterOverlap
internal enum class RulerPanel { Exposure, Focus, WhiteBalance }

/** Present while the user is rearranging the slots: which slot is picked, and how to pick one. */
internal class SlotEditing(val selected: ControlSlot?, val onSelect: (ControlSlot) -> Unit)

/**
 * The controls below the viewfinder: the camera row (two slots around the lens rail), the ruler row, the shutter
 * cluster (two slots on each side of the shutter) and the footer (gallery, Photo/Video, drawer chevrons). What sits in
 * each slot comes from the user's [com.rawr.camera.model.ControlArrangement].
 */
@Composable
internal fun ControlTray(
    context: ElementContext,
    latestImageUri: Uri?,
    onOpenLatestImage: () -> Unit,
    onOpenRenderer: () -> Unit,
    onOpenLensSettings: (String) -> Unit,
    videoControls: VideoControlState,
    onToggleVideoRecording: () -> Unit,
    selectedRulers: RulerPanel,
    lensPickerOpen: Boolean,
    lensGroups: List<PhysicalLensGroup>,
    preferredLensVariants: Map<String, String>,
    onOpenLensPicker: () -> Unit,
    onCloseLensPicker: () -> Unit,
    onPickLensVariant: (String) -> Unit,
    editing: SlotEditing?,
    onStartEditing: () -> Unit,
    modifier: Modifier
) {
    val state = context.state
    val dispatch = context.dispatch
    val overlay = context.overPreview
    val photo = state.captureMode == CaptureMode.Photo
    val videoLocked = context.videoLocked
    val arrangement = context.quick.arrangement
    // Minimal leaves the lenses, the shutter, the gallery and Photo/Video; rearranging shows everything again.
    val minimal = arrangement.minimal && editing == null
    val slots = if (minimal) emptyMap() else arrangement.slots(state.captureMode)
    // Volume down still shoots with the shutter hidden; a running self-timer brings it back to show the count.
    val shutterShown = !photo || arrangement.showShutter || state.selfTimerRemainingMs != null
    val onSelectRulers = context.onSelectRulers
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

    @Composable
    fun Slot(slot: ControlSlot, size: Modifier) {
        val element = slots[slot]
        if (editing != null) {
            EditableSlot(slot, element, context, editing.selected == slot, size) { editing.onSelect(slot) }
        } else if (element != null) {
            ElementButton(element, context, size)
        }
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
            Slot(ControlSlot.CameraRowStart, Modifier.size(48.dp))
            LensRail(
                state = state,
                groups = lensGroups,
                preferredVariants = preferredLensVariants,
                enabled = !videoLocked && editing == null,
                overPreview = overlay,
                pickerOpen = lensPickerOpen,
                onOpenPicker = onOpenLensPicker,
                onClosePicker = onCloseLensPicker,
                onPickVariant = onPickLensVariant,
                onSelectLens = { dispatch(SelectLens(it)) },
                onOpenLensSettings = onOpenLensSettings,
                modifier = Modifier.weight(1f)
            )
            Slot(ControlSlot.CameraRowEnd, Modifier.size(48.dp))
        }

        Row(
            Modifier.fillMaxWidth().height(CaptureDimens.ExposureControlHeight)
                .padding(start = if (rulers == RulerPanel.Exposure) 12.dp else 0.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (rulers != RulerPanel.Exposure && !minimal) {
                Box(Modifier.width(SideColumnWidth), contentAlignment = Alignment.Center) {
                    CaptureButton(
                        tag = CaptureTestTags.panelItem("exposure_rulers"),
                        description = "Return to exposure sliders",
                        modifier = Modifier.size(UtilitySize).background(TileColor, UtilityShape),
                        onClick = { onSelectRulers(RulerPanel.Exposure) }
                    ) { CaptureText("EXP", orientation = state.orientation, size = 10) }
                }
            }
            if (!minimal) Box(Modifier.weight(1f)) {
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

        Box(Modifier.fillMaxWidth().height(ClusterBoxHeight + FooterHeight - FooterOverlap)) {
            val left = listOf(ControlSlot.ShutterLeftTop, ControlSlot.ShutterLeftBottom)
            val right = listOf(ControlSlot.ShutterRightTop, ControlSlot.ShutterRightBottom)
            // Editing shows every slot, filled or not; otherwise a side with one element centres it.
            val shownLeft = if (editing != null) left else left.filter { it in slots }
            val shownRight = if (editing != null) right else right.filter { it in slots }
            Box(
                Modifier.fillMaxWidth().height(ClusterBoxHeight)
                    // A long press on the cluster itself, between and around its buttons, starts rearranging.
                    .then(if (editing == null) Modifier.pointerInput(Unit) {
                        detectTapGestures(onLongPress = { onStartEditing() })
                    } else Modifier)
            ) {
                ClusterDividers(shownLeft.size, shownRight.size)
                Row(
                    Modifier.align(Alignment.Center).fillMaxHeight().width(ClusterWidth - ClusterMargin * 2),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val actionModifier = Modifier.fillMaxWidth().height(ClusterSlotHeight)
                    Column(Modifier.width(ClusterSlotWidth), verticalArrangement = Arrangement.spacedBy(ClusterRowGap)) {
                        shownLeft.forEach { Slot(it, actionModifier) }
                    }
                    Box(Modifier.width(ClusterCenter), contentAlignment = Alignment.Center) {
                        Box(if (editing != null) Modifier.alpha(.3f) else Modifier) {
                            if (photo && shutterShown) {
                                Shutter(dispatch, Modifier, state.selfTimerRemainingMs != null, state.longExposure)
                            } else if (!photo) {
                                VideoRecordButton(
                                    videoControls, state.orientation, onToggleVideoRecording,
                                    countingDown = state.selfTimerRemainingMs != null
                                )
                            }
                        }
                        // No captures while rearranging.
                        if (editing != null && shutterShown) Box(Modifier.size(ShutterTouchSize).pointerInput(Unit) { detectTapGestures { } })
                    }
                    Column(Modifier.width(ClusterSlotWidth), verticalArrangement = Arrangement.spacedBy(ClusterRowGap)) {
                        shownRight.forEach { Slot(it, actionModifier) }
                    }
                }
            }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(FooterHeight)) {
                Box(Modifier.align(Alignment.CenterStart).width(SideColumnWidth), contentAlignment = Alignment.Center) {
                    Thumbnail(
                        state, latestImageUri, onOpenLatestImage, Modifier,
                        onLongClick = onOpenRenderer,
                        enabled = !videoLocked && editing == null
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
                                mode.name, if (active) LabelColor else context.mutedLabel, Orientation.Portrait,
                                overPreview = overlay
                            )
                            if (active) {
                                Box(
                                    Modifier.align(Alignment.Center).offset(y = 10.dp)
                                        .size(width = 6.dp, height = 1.dp).background(GlowAccent)
                                )
                            }
                        }
                    }
                }
                // ^ opens the bottom drawer (the swipe-up), v the top drawer (the pull-down); a drawer with no
                // pages has no chevron.
                if (editing == null) Row(Modifier.align(Alignment.CenterEnd).padding(end = 6.dp)) {
                    if (arrangement.bottomDrawer.isNotEmpty()) {
                        DrawerChevron(CaptureTestTags.BOTTOM_DRAWER_OPEN, "Bottom drawer", up = true, enabled = !videoLocked) {
                            context.onOpenDrawer(DrawerEdge.Bottom, null)
                        }
                    }
                    if (arrangement.topDrawer.isNotEmpty()) {
                        DrawerChevron(CaptureTestTags.TOP_DRAWER_OPEN, "Top drawer", up = false, enabled = true) {
                            context.onOpenDrawer(DrawerEdge.Top, null)
                        }
                    }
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
    ) { DrawerChevronGlyph(up) }
}

/** The faded divider between the rows of a two-button side; an active action glows its own label instead. */
@Composable
private fun ClusterDividers(left: Int, right: Int) {
    Canvas(Modifier.fillMaxSize()) { drawClusterDividers(left, right) }
}

internal fun DrawScope.drawClusterDividers(left: Int, right: Int) {
    val start = size.width / 2f - ClusterWidth.toPx() / 2f
    val end = size.width / 2f + ClusterWidth.toPx() / 2f
    val centerLeft = size.width / 2f - ClusterCenter.toPx() / 2f
    val centerRight = size.width / 2f + ClusterCenter.toPx() / 2f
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
    if (left == 2) divider(start + ClusterMargin.toPx() + dividerInset, centerLeft - dividerInset / 2f)
    if (right == 2) divider(centerRight + dividerInset / 2f, end - ClusterMargin.toPx() - dividerInset)
}
