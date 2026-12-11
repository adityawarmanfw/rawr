package com.rawr.camera.ui

import com.rawr.camera.i18n.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rawr.camera.ui.controls.GlowBox

/** Dark drop shadow keeps viewfinder glyphs legible on bright and dark scenes alike. */
private val ViewfinderGlyphShadow =
    Shadow(color = Color.Black.copy(alpha = .85f), offset = Offset(1.5f, 1.5f), blurRadius = 5f)

internal val ViewfinderTextStyle = TextStyle(shadow = ViewfinderGlyphShadow)

@Composable
internal fun ContrastIcon(icon: ImageVector, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size)) {
        Icon(
            icon,
            contentDescription = null,
            tint = Color.Black.copy(alpha = .8f),
            modifier = Modifier.matchParentSize().offset(1.dp, 1.dp)
        )
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.matchParentSize())
    }
}

@Composable
internal fun ParamShell(
    icon: ImageVector,
    title: String,
    /** Read where the text is drawn and in the semantics block, so a live value re-runs those and not the control. */
    valueText: () -> String,
    locked: Boolean,
    testTag: String,
    semanticsDescription: () -> String,
    modifier: Modifier = Modifier
) {
    val contentColor = if (locked) CaptureColors.Accent else Color.White.copy(alpha = .62f)
    val valueColor = if (locked) CaptureColors.AccentSoft else Color.White.copy(alpha = .95f)
    // Bare instrument styling (mirrors LensSelector): no card, no border —
    // icon + text only, accent carries the locked state.
    // Gesture exclusion keeps edge columns (ISO left, Focus right) scrubbing
    // instead of losing outward strokes to system navigation.
    Box(
        modifier
            .testTag(testTag)
            .systemGestureExclusion()
            .semantics { contentDescription = semanticsDescription() },
        contentAlignment = Alignment.Center
    ) {
        // Two-line stacked cell: value above, icon + title below.
        // Never rotated: keeps its orientation in every device posture.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            ParamValue(valueText, valueColor)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                ContrastIcon(icon, contentColor, 14.dp)
                Text(
                    tr(title),
                    color = contentColor,
                    fontFamily = CaptureMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    letterSpacing = .4.sp,
                    maxLines = 1,
                    style = ViewfinderTextStyle,
                    modifier = Modifier.padding(start = 3.dp)
                )
                if (locked) {
                    Box(
                        Modifier
                            .padding(start = 3.dp)
                            .size(4.dp)
                            .background(CaptureColors.Accent, androidx.compose.foundation.shape.CircleShape)
                    )
                }
            }
        }
    }
}

/** The value line of a param cell, its own scope so a live value recomposes this text and nothing around it. */
@Composable
private fun ParamValue(valueText: () -> String, color: Color) {
    Text(
        tr(valueText()),
        color = color,
        fontFamily = CaptureMono,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = ViewfinderTextStyle
    )
}

@Composable
internal fun ToggleKey(
    icon: ImageVector?,
    label: String,
    active: Boolean,
    testTag: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null
) {
    val haptics = LocalCaptureHaptics.current
    val contentColor = if (icon == null) {
        if (active) CaptureColors.Accent else Color.White.copy(alpha = .66f)
    } else {
        if (active) CaptureColors.Accent else Color.White.copy(alpha = .55f)
    }
    Box(
        modifier
            .widthIn(min = if (icon == null) 48.dp else CaptureDimens.CompactPillMinWidth)
            .height(if (icon == null) 46.dp else CaptureDimens.PillHeight)
            .testTag(testTag)
            .captureCombinedClickable(
                shape = CapturePillRippleShape,
                role = Role.Button,
                onClick = {
                    haptics.selection()
                    onClick()
                },
                onLongClickLabel = onLongClickLabel,
                onLongClick =
                    onLongClick?.let { action ->
                        {
                            haptics.longPress()
                            action()
                        }
                    }
            )
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Switch
                onClick {
                    haptics.selection()
                    onClick()
                    true
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (icon == null) {
            // A longer label at a larger font shrinks a step at a time rather than ending in an ellipsis.
            var fitScale by remember(label) { mutableFloatStateOf(1f) }
            // The glow draws the label several times in one pass; each copy steps from the same scale, so it is one step.
            val scale = fitScale
            GlowBox(active) { tint ->
                Text(
                    tr(label),
                    onTextLayout = { if (it.hasVisualOverflow && scale > .55f) fitScale = minOf(fitScale, scale * .9f) },
                    color = tint ?: contentColor,
                    style = CaptureLabelStyle.copy(fontSize = (11 * fitScale).sp, letterSpacing = .6.sp, fontFeatureSettings = null),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
                Text(
                    tr(label),
                    color = contentColor,
                    fontFamily = CaptureMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 7.sp,
                    letterSpacing = .5.sp,
                    maxLines = 1
                )
            }
        }
    }
}
