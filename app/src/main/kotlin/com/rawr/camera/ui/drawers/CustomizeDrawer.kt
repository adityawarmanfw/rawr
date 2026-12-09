package com.rawr.camera.ui.drawers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rawr.camera.model.CaptureElement
import com.rawr.camera.model.CaptureMode
import com.rawr.camera.model.ControlArrangement
import com.rawr.camera.model.ControlSlot
import com.rawr.camera.model.DrawerEdge
import com.rawr.camera.model.DrawerPage
import com.rawr.camera.ui.CaptureButton
import com.rawr.camera.ui.CaptureTestTags
import com.rawr.camera.ui.CaptureText
import com.rawr.camera.ui.LabelColor
import com.rawr.camera.ui.MutedLabelColor

/**
 * The customize drawer: comes down from the top like the quick controls while the slots below are being
 * rearranged. With a slot picked it lists what can go there; otherwise it lets each drawer page move between
 * the drawers. Closing it (X or a swipe up) finishes rearranging.
 */
@Composable
internal fun CustomizeDrawer(
    mode: CaptureMode,
    arrangement: ControlArrangement,
    selectedSlot: ControlSlot?,
    onChange: (ControlArrangement) -> Unit,
    onDeselect: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier
) {
    val changed = arrangement != ControlArrangement.Default
    PanelShell(
        title = "Customize",
        tag = CaptureTestTags.EDIT_PANEL,
        onClose = onDone,
        modifier = modifier,
        edge = DrawerEdge.Top,
        closeTag = CaptureTestTags.EDIT_DONE,
        titleContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CaptureText("Customize · ${mode.name}", LabelColor, size = 15, emphasized = true,
                    modifier = Modifier.padding(start = 8.dp, end = 4.dp))
                CaptureButton(
                    tag = CaptureTestTags.EDIT_RESET,
                    description = "Reset every slot and drawer to the default",
                    enabled = changed,
                    modifier = Modifier.height(48.dp),
                    onClick = { onChange(ControlArrangement.Default) }
                ) {
                    CaptureText("Reset", if (changed) MutedLabelColor else MutedLabelColor.copy(alpha = .4f),
                        modifier = Modifier.padding(horizontal = 8.dp))
                }
            }
        }
    ) {
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (selectedSlot == null) DrawerChoices(mode, arrangement, onChange)
            else SlotChoices(mode, arrangement, selectedSlot, onChange, onDeselect)
        }
    }
}

@Composable
private fun DrawerChoices(mode: CaptureMode, arrangement: ControlArrangement, onChange: (ControlArrangement) -> Unit) {
    CaptureText(
        "Tap a slot below to choose what goes there. ${mode.name} and the other mode each keep their own.",
        MutedLabelColor, size = 11, maxLines = 3, modifier = Modifier.padding(horizontal = 2.dp)
    )
    val edges = listOf(DrawerEdge.Top, DrawerEdge.Bottom, null)
    DrawerPage.entries.forEach { page ->
        SegmentedRow("drawer_${page.id}", page.label, listOf("Top", "Bottom", "Off"), edges.indexOf(arrangement.drawerOf(page)),
            enabled = true) { picked -> onChange(arrangement.movePage(page, edges[picked])) }
    }
}

@Composable
private fun SlotChoices(
    mode: CaptureMode,
    arrangement: ControlArrangement,
    slot: ControlSlot,
    onChange: (ControlArrangement) -> Unit,
    onDeselect: () -> Unit
) {
    val current = arrangement.element(mode, slot)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CaptureText(slot.label, LabelColor, emphasized = true, modifier = Modifier.padding(start = 2.dp).weight(1f))
        CaptureButton(
            tag = CaptureTestTags.panelItem("edit_back"),
            description = "Back to the drawers",
            modifier = Modifier.height(36.dp),
            onClick = onDeselect
        ) { CaptureText("Drawers", MutedLabelColor, modifier = Modifier.padding(horizontal = 8.dp)) }
    }
    val choices: List<CaptureElement?> = listOf(null) + CaptureElement.availableIn(mode)
    choices.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { element ->
                val elsewhere = element != null && arrangement.slotOf(mode, element)?.let { it != slot } == true
                QuickTile(
                    id = CaptureTestTags.choiceId(element),
                    label = element?.label ?: "Empty",
                    modifier = Modifier.weight(1f),
                    active = element == current,
                    detail = if (elsewhere) "In use · swaps" else null
                ) { onChange(arrangement.assign(mode, slot, element)) }
            }
            repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
