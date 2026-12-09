package com.rawr.camera.ui.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rawr.camera.model.CaptureElement
import com.rawr.camera.model.CaptureMode
import com.rawr.camera.model.ControlArrangement
import com.rawr.camera.model.ControlSlot
import com.rawr.camera.model.DrawerEdge
import com.rawr.camera.model.DrawerPage
import com.rawr.camera.ui.CaptureButton
import com.rawr.camera.ui.CaptureColors
import com.rawr.camera.ui.CaptureTestTags
import com.rawr.camera.ui.CaptureText
import com.rawr.camera.ui.LabelColor
import com.rawr.camera.ui.LocalCaptureHaptics
import com.rawr.camera.ui.MutedLabelColor
import com.rawr.camera.ui.PanelColor
import com.rawr.camera.ui.SelectionColor
import com.rawr.camera.ui.TileColor
import com.rawr.camera.ui.TileShape
import com.rawr.camera.ui.drawers.SegmentedRow

/**
 * A slot while rearranging: its element drawn as usual but inert, framed so empty slots show too. A tap picks
 * the slot for the editor panel.
 */
@Composable
internal fun EditableSlot(
    slot: ControlSlot,
    element: CaptureElement?,
    context: ElementContext,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val haptics = LocalCaptureHaptics.current
    val frame = if (selected) CaptureColors.Accent else Color.White.copy(alpha = .28f)
    Box(
        modifier.padding(2.dp).clip(TileShape)
            .background(if (selected) CaptureColors.Accent.copy(alpha = .14f) else Color.White.copy(alpha = .05f), TileShape)
            .border(1.dp, frame, TileShape),
        contentAlignment = Alignment.Center
    ) {
        if (element != null) ElementButton(element, context, Modifier.matchParentSize())
        else CaptureText("+", MutedLabelColor, size = 16)
        // On top of the element, so its own tap and hold never fire while rearranging.
        Box(
            Modifier.matchParentSize().testTag(CaptureTestTags.editSlot(slot))
                .pointerInput(slot) { detectTapGestures { haptics.selection(); onClick() } }
                .clearAndSetSemantics {
                    contentDescription = "${slot.label}: ${element?.label ?: "empty"}"
                    role = Role.Button
                    this.selected = selected
                    onClick { onClick(); true }
                }
        )
    }
}

/**
 * The editor that floats over the viewfinder while rearranging. With a slot picked it lists what can go there;
 * otherwise it says how to start and lets each drawer page move between the drawers.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ArrangementPanel(
    mode: CaptureMode,
    arrangement: ControlArrangement,
    selectedSlot: ControlSlot?,
    onChange: (ControlArrangement) -> Unit,
    onDeselect: () -> Unit,
    onDone: () -> Unit,
    maxHeight: Dp,
    modifier: Modifier
) {
    Column(
        modifier.testTag(CaptureTestTags.EDIT_PANEL).background(PanelColor, RoundedCornerShape(14.dp))
            .pointerInput(Unit) { detectTapGestures { } }
            .heightIn(max = maxHeight)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            CaptureText("Customize · ${mode.name}", size = 15, emphasized = true)
            Spacer(Modifier.weight(1f))
            CaptureButton(
                tag = CaptureTestTags.EDIT_RESET,
                description = "Reset every slot and drawer to the default",
                enabled = arrangement != ControlArrangement.Default,
                modifier = Modifier.height(40.dp),
                onClick = { onChange(ControlArrangement.Default) }
            ) {
                CaptureText(
                    "Reset", if (arrangement != ControlArrangement.Default) LabelColor else MutedLabelColor.copy(alpha = .5f),
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
            CaptureButton(
                tag = CaptureTestTags.EDIT_DONE,
                description = "Done customizing",
                modifier = Modifier.height(40.dp).background(CaptureColors.Accent, RoundedCornerShape(20.dp)),
                onClick = onDone
            ) { CaptureText("Done", Color.Black, modifier = Modifier.padding(horizontal = 16.dp), emphasized = true) }
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (selectedSlot == null) {
                CaptureText(
                    "Tap a slot to choose what goes there. ${mode.name} and the other mode each keep their own.",
                    MutedLabelColor, size = 11, maxLines = 3, modifier = Modifier.padding(bottom = 4.dp)
                )
                CaptureText("Drawers", LabelColor, size = 12, emphasized = true)
                val choices = listOf("Top", "Bottom", "Off")
                DrawerPage.entries.forEach { page ->
                    val index = when (arrangement.drawerOf(page)) {
                        DrawerEdge.Top -> 0
                        DrawerEdge.Bottom -> 1
                        null -> 2
                    }
                    SegmentedRow("drawer_${page.id}", page.label, choices, index, enabled = true) { picked ->
                        onChange(arrangement.movePage(page, listOf(DrawerEdge.Top, DrawerEdge.Bottom, null)[picked]))
                    }
                }
            } else {
                val current = arrangement.element(mode, selectedSlot)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CaptureText(selectedSlot.label, LabelColor, size = 12, emphasized = true)
                    Spacer(Modifier.weight(1f))
                    CaptureButton(
                        tag = CaptureTestTags.panelItem("edit_back"),
                        description = "Back to the drawers",
                        modifier = Modifier.height(36.dp),
                        onClick = onDeselect
                    ) { CaptureText("Drawers", MutedLabelColor, size = 11, modifier = Modifier.padding(horizontal = 8.dp)) }
                }
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ElementChoice(null, "Empty", current == null, placedElsewhere = false) {
                        onChange(arrangement.assign(mode, selectedSlot, null))
                    }
                    CaptureElement.availableIn(mode).forEach { element ->
                        val elsewhere = arrangement.slotOf(mode, element)?.let { it != selectedSlot } == true
                        ElementChoice(element, element.label, element == current, elsewhere) {
                            onChange(arrangement.assign(mode, selectedSlot, element))
                        }
                    }
                }
                CaptureText(
                    "A marked element is in another slot; picking it swaps the two.",
                    MutedLabelColor, size = 10, maxLines = 2, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ElementChoice(element: CaptureElement?, label: String, selected: Boolean, placedElsewhere: Boolean, onClick: () -> Unit) {
    CaptureButton(
        tag = CaptureTestTags.editChoice(element),
        description = label + if (placedElsewhere) ", in another slot" else "",
        active = selected,
        role = Role.RadioButton,
        modifier = Modifier.height(36.dp).background(if (selected) SelectionColor else TileColor, RoundedCornerShape(18.dp)),
        onClick = onClick
    ) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            CaptureText(label, if (selected) LabelColor else MutedLabelColor, size = 12, emphasized = selected)
            if (placedElsewhere) Box(Modifier.padding(start = 6.dp).size(5.dp).background(CaptureColors.Accent, CircleShape))
        }
    }
}
