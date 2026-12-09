package com.rawr.camera.ui.drawers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.remember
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
import com.rawr.camera.model.GlowColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import com.rawr.camera.ui.TileColor
import com.rawr.camera.ui.TileShape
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
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(remember(selectedSlot) { ScrollState(0) }),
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
    SectionLabel("Drawers")
    val edges = listOf(DrawerEdge.Top, DrawerEdge.Bottom, null)
    DrawerPage.entries.forEach { page ->
        SegmentedRow("drawer_${page.id}", page.label, listOf("Top", "Bottom", "Off"), edges.indexOf(arrangement.drawerOf(page)),
            enabled = true) { picked -> onChange(arrangement.movePage(page, edges[picked])) }
    }
    SectionLabel("Screen")
    SegmentedRow("minimal", "Minimal controls", listOf("Off", "On"), if (arrangement.minimal) 1 else 0, enabled = true) {
        onChange(arrangement.copy(minimal = it == 1))
    }
    SegmentedRow("lenses", "Lenses", listOf("Grouped", "Separate"), if (arrangement.groupLenses) 0 else 1, enabled = true) {
        onChange(arrangement.copy(groupLenses = it == 0))
    }
    SegmentedRow("viewfinder_controls", "Viewfinder controls", listOf("Off", "On"), if (arrangement.viewfinderControls) 1 else 0,
        enabled = true) { onChange(arrangement.copy(viewfinderControls = it == 1)) }
    SegmentedRow("sliders", "Sliders", listOf("Off", "On"), if (arrangement.sliders) 1 else 0, enabled = true) {
        onChange(arrangement.copy(sliders = it == 1))
    }
    CaptureText(
        "Minimal keeps the lenses, shutter and gallery; turn it off from Tools, or hold beside the shutter to come back " +
            "here. Separate gives every lens variant its own button. Viewfinder controls are the scrubs along the bottom " +
            "of the viewfinder; sliders are the rulers under the lenses.",
        MutedLabelColor, size = 10, maxLines = 5, modifier = Modifier.padding(horizontal = 2.dp)
    )
    GlowColorRow(arrangement.glow) { onChange(arrangement.copy(glow = it)) }
}

@Composable
private fun SectionLabel(text: String) {
    CaptureText(text, MutedLabelColor, size = 11, emphasized = true, modifier = Modifier.padding(start = 2.dp, top = 6.dp))
}

/** The accent colour, as a row of swatches; the chosen one is ringed. */
@Composable
private fun GlowColorRow(selected: GlowColor, onSelect: (GlowColor) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(TileColor, TileShape).padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CaptureText("Accent", LabelColor, modifier = Modifier.width(96.dp), maxLines = 2, emphasized = true)
        Column(Modifier.weight(1f)) { GlowColor.entries.chunked(8).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            row.forEach { color ->
                val active = color == selected
                CaptureButton(
                    tag = CaptureTestTags.panelItem("glow_${color.id}"),
                    description = "${color.label} accent",
                    active = active,
                    role = Role.RadioButton,
                    modifier = Modifier.size(width = 26.dp, height = 40.dp),
                    onClick = { onSelect(color) }
                ) {
                    Box(
                        Modifier.size(20.dp)
                            .then(if (active) Modifier.border(1.5.dp, LabelColor, CircleShape) else Modifier)
                            .padding(if (active) 3.dp else 2.dp)
                            .background(Color(color.argb), CircleShape)
                    )
                }
            }
        }
        } }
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
