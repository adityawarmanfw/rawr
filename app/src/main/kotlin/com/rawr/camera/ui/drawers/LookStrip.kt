package com.rawr.camera.ui.drawers

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.rawr.camera.model.CaptureMode
import com.rawr.camera.model.FilmStripItem
import com.rawr.camera.ui.CaptureButton
import com.rawr.camera.ui.CaptureColors
import com.rawr.camera.ui.CaptureTestTags
import com.rawr.camera.ui.CaptureText
import com.rawr.camera.ui.LabelColor
import com.rawr.camera.ui.MutedLabelColor
import com.rawr.camera.ui.controls.PreviewLabelMuted

/** The strip for the look the capture screen is showing, with the same locks as the Look drawer. */
@Composable
internal fun LookStrip(context: DrawerContext, modifier: Modifier = Modifier) {
    val source = rememberLookSource(
        context.state, context.dispatch,
        context.renderProfiles.copy(locked = context.renderProfiles.locked || context.videoLocked),
        context.onSelectRenderProfile, context.filmQuick, context.onFilmEvent,
        videoMode = context.state.captureMode == CaptureMode.Video
    )
    LookStrip(source, modifier)
}

private enum class LookStripMode { Collapsed, Looks, Params }

/** The collapsed strip; the open one adds a row of cells. */
internal val LookStripHeight = 40.dp
private val StripRowHeight = LookStripHeight
private val StripCellWidth = 84.dp

/**
 * The look, compact, over the bottom of the viewfinder: bare text with a shadow, no cards. Collapsed it is the look's
 * name (tap to pick another) and PARAMS; PARAMS opens a row of scrub cells for the look's controls with the sections
 * under it. It edits the same look as the Look drawer.
 */
@Composable
internal fun LookStrip(source: LookSource, modifier: Modifier = Modifier) {
    var mode by remember { mutableStateOf(LookStripMode.Collapsed) }
    val quick = source.quick
    val sections = quick?.sections.orEmpty()
    var sectionKey by remember(sections.map { it.key }) { mutableStateOf(sections.firstOrNull()?.key) }
    val section = sections.firstOrNull { it.key == sectionKey } ?: sections.firstOrNull()
    // A look without controls (LOG) has nothing to open.
    LaunchedEffect(quick == null) { if (quick == null && mode == LookStripMode.Params) mode = LookStripMode.Collapsed }
    val changed = quick?.params?.values?.any { !it.isDefault } == true
    Column(
        // Plain taps on the strip must not fall through to tap-to-focus.
        modifier.fillMaxWidth().testTag(CaptureTestTags.LOOK_STRIP).pointerInput(Unit) { detectTapGestures(onTap = {}) },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when (mode) {
            LookStripMode.Collapsed -> Row(
                Modifier.fillMaxWidth().height(StripRowHeight).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StripButton("look_strip_title", "Look ${source.title}. Tap to choose a look.", onClick = { mode = LookStripMode.Looks }) {
                    CaptureText(source.title.replace('_', ' '), LabelColor, size = 13, emphasized = true, overPreview = true)
                    if (changed) Box(Modifier.padding(start = 6.dp).size(5.dp).background(CaptureColors.Accent, CircleShape))
                }
                Spacer(Modifier.weight(1f))
                StripButton(
                    "look_strip_params", "Look parameters", enabled = quick != null,
                    onClick = { mode = LookStripMode.Params }
                ) { CaptureText("PARAMS ›", if (quick != null) LabelColor else PreviewLabelMuted, size = 12, overPreview = true) }
            }

            LookStripMode.Looks -> Row(
                Modifier.fillMaxWidth().height(StripRowHeight),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StripButton("look_strip_back", "Back", onClick = { mode = LookStripMode.Collapsed }) {
                    CaptureText("‹", LabelColor, size = 18, overPreview = true)
                }
                LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(source.choices.withIndex().toList(), key = { it.index }) { (index, choice) ->
                        StripButton(
                            "look_strip_pick_$index", choice.label, active = choice.selected,
                            onClick = { choice.onSelect(); mode = LookStripMode.Collapsed }
                        ) {
                            CaptureText(
                                choice.label, if (choice.selected) CaptureColors.Accent else PreviewLabelMuted,
                                size = 12, emphasized = choice.selected, overPreview = true
                            )
                        }
                    }
                }
            }

            LookStripMode.Params -> if (quick != null && section != null) Column(Modifier.fillMaxWidth()) {
                val items = section.subsections.flatMap { it.items }
                LazyRow(
                    Modifier.fillMaxWidth().height(CellHeight).padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(items, key = ::stripItemKey) { item ->
                        val cell = Modifier.width(StripCellWidth)
                        when (item) {
                            is FilmStripItem.Numeric -> quick.params[item.key]?.let { LookScrubCell(it, source, cell, overPreview = true) }
                            is FilmStripItem.Discrete -> quick.discretes[item.key]?.let { LookChoiceCell(it, source, cell, overPreview = true) }
                            is FilmStripItem.Flag -> quick.flags[item.key]?.let { LookToggleCell(it, source, cell, overPreview = true) }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().height(StripRowHeight), verticalAlignment = Alignment.CenterVertically) {
                    StripButton("look_strip_back", "Back", onClick = { mode = LookStripMode.Collapsed }) {
                        CaptureText("‹", LabelColor, size = 18, overPreview = true)
                    }
                    LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(sections, key = { it.key }) { candidate ->
                            val active = candidate.key == section.key
                            StripButton(
                                "look_strip_section_${candidate.key}", candidate.label, active = active, role = Role.Tab,
                                onClick = { sectionKey = candidate.key }
                            ) {
                                CaptureText(
                                    candidate.label, if (active) LabelColor else PreviewLabelMuted,
                                    size = 12, emphasized = active, overPreview = true,
                                    glow = if (active) CaptureColors.Accent else null
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun stripItemKey(item: FilmStripItem): String = when (item) {
    is FilmStripItem.Numeric -> "n:${item.key}"
    is FilmStripItem.Discrete -> "d:${item.key}"
    is FilmStripItem.Flag -> "f:${item.key}"
}

/** A tap target of the strip: only its text shows. */
@Composable
private fun StripButton(
    id: String,
    description: String,
    enabled: Boolean = true,
    active: Boolean? = null,
    role: Role = Role.Button,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    CaptureButton(
        tag = CaptureTestTags.panelItem(id),
        description = description,
        enabled = enabled,
        active = active,
        role = role,
        modifier = Modifier.height(StripRowHeight),
        onClick = onClick
    ) {
        Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) { content() }
    }
}
