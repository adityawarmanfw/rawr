package com.rawr.camera.settings.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import com.rawr.camera.settings.model.LookControl
import com.rawr.camera.settings.model.LookSettings
import com.rawr.camera.settings.model.SigmoidPreset
import com.rawr.camera.settings.model.withSigmoidPreset
import kotlin.math.roundToInt

// Look Editor rows for every plain slider and choice the look engine implements (LookControl), grouped
// like darktable's modules.

internal fun lookEditorTag(slug: String) = SettingsTestTags.row("Rextone", slug)

/** Test tag slug of a control: its name in snake case (CbHueShift -> cb_hue_shift). */
private fun LookControl.slug(): String = name.replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").lowercase()

/** One control: a switch for Off / On, a dropdown for other choices, a slider otherwise. */
@Composable
internal fun LookControlRow(
    look: LookSettings,
    set: (LookSettings) -> Unit,
    c: LookControl,
    label: String,
    step: Float = 1f,
    decimals: Int = 0,
    unit: String = "",
    trackColors: List<androidx.compose.ui.graphics.Color>? = null
) {
    val choices = c.choices
    val tag = lookEditorTag(c.slug())
    when {
        choices == listOf("Off", "On") ->
            SettingsSwitchRow(label, look[c] >= 0.5f, testTag = tag) { set(look.with(c, if (it) 1f else 0f)) }
        choices != null ->
            DropdownChoiceRow(label, look[c].roundToInt(), choices.indices.toList(), { choices[it] }, testTag = tag) {
                set(look.with(c, it.toFloat()))
            }
        else -> StandaloneNumericSliderRow(
            identity = "look_${c.name}", label = label, minimum = c.min, maximum = c.max, step = step,
            decimals = decimals, value = look[c], defaultValue = c.default, unit = unit, testTag = tag, trackColors = trackColors,
            onValueChange = { set(look.with(c, it)) }
        )
    }
}

/** sigmoid: darktable's presets, colour processing, display targets and (collapsed) primaries. */
@Composable
internal fun SigmoidExtraRows(look: LookSettings, set: (LookSettings) -> Unit) {
    val current = SigmoidPreset.entries.firstOrNull { look.withSigmoidPreset(it) == look }
    DropdownChoiceRow("Preset", current, listOf<SigmoidPreset?>(null) + SigmoidPreset.entries,
        { it?.label ?: "custom" }, testTag = lookEditorTag("sigmoid_preset")) { p ->
        if (p != null) set(look.withSigmoidPreset(p))
    }
    LookControlRow(look, set, LookControl.SigmoidMethod, "Color processing")
    if (look[LookControl.SigmoidMethod] < 0.5f) {
        LookControlRow(look, set, LookControl.SigmoidHuePreservation, "Preserve hue", 0.5f, 1, " %")
    }
    LookControlRow(look, set, LookControl.SigmoidBlack, "Target black", 0.0001f, 4, " %")
    LookControlRow(look, set, LookControl.SigmoidWhite, "Target white", 1f, 0, " %")
    CollapsibleSettingsCard("Primaries", testTag = lookEditorTag("sigmoid_primaries")) {
        LookControlRow(look, set, LookControl.SigmoidRedInset, "Red attenuation", 0.1f, 1, " %")
        LookControlRow(look, set, LookControl.SigmoidRedRotation, "Red rotation", 0.1f, 1, "°")
        LookControlRow(look, set, LookControl.SigmoidGreenInset, "Green attenuation", 0.1f, 1, " %")
        LookControlRow(look, set, LookControl.SigmoidGreenRotation, "Green rotation", 0.1f, 1, "°")
        LookControlRow(look, set, LookControl.SigmoidBlueInset, "Blue attenuation", 0.1f, 1, " %")
        LookControlRow(look, set, LookControl.SigmoidBlueRotation, "Blue rotation", 0.1f, 1, "°")
        LookControlRow(look, set, LookControl.SigmoidPurity, "Recover purity", 0.1f, 1, " %")
    }
}

/** filmic rgb: look tab extras in front, display / options tab collapsed. */
@Composable
internal fun FilmicExtraRows(look: LookSettings, set: (LookSettings) -> Unit) {
    LookControlRow(look, set, LookControl.FilmicBalance, "Shadows ↔ highlights balance", 0.1f, 1, " %")
    LookControlRow(look, set, LookControl.FilmicSaturation, "Extreme luminance saturation", 0.1f, 1, " %")
    CollapsibleSettingsCard("Display and options", testTag = lookEditorTag("filmic_more")) {
        LookControlRow(look, set, LookControl.FilmicBlackTarget, "Target black luminance", 0.0001f, 4, " %")
        LookControlRow(look, set, LookControl.FilmicWhiteTarget, "Target white luminance", 1f, 0, " %")
        LookControlRow(look, set, LookControl.FilmicHighlights, "Contrast in highlights")
        LookControlRow(look, set, LookControl.FilmicShadows, "Contrast in shadows")
        LookControlRow(look, set, LookControl.FilmicCustomGrey, "Use custom middle-gray values")
        if (look[LookControl.FilmicCustomGrey] >= 0.5f) {
            LookControlRow(look, set, LookControl.FilmicGreySource, "Middle gray luminance", 0.01f, 2, " %")
            LookControlRow(look, set, LookControl.FilmicGreyTarget, "Target middle gray", 0.01f, 2, " %")
        }
        LookControlRow(look, set, LookControl.FilmicAutoHardness, "Auto adjust hardness")
        if (look[LookControl.FilmicAutoHardness] < 0.5f) {
            LookControlRow(look, set, LookControl.FilmicHardness, "Hardness", 0.01f, 2)
        }
    }
}

/** Profile curve: the DNG SDK render's exposure and shadows. */
@Composable
internal fun ProfileCurveRows(look: LookSettings, set: (LookSettings) -> Unit) {
    LookControlRow(look, set, LookControl.ProfileExposure, "Exposure", 0.01f, 2, " EV")
    LookControlRow(look, set, LookControl.ProfileShadows, "Shadows", 0.1f, 1)
}

/** colour balance rgb: chroma, saturation and brilliance in the shadows, mid-tones and highlights (one of the three at a time). */
@Composable
internal fun ColorRangeRows(look: LookSettings, set: (LookSettings) -> Unit, which: Int) {
    val rows = when (which) {
        0 -> listOf(LookControl.CbChromaShadows, LookControl.CbChromaMidtones, LookControl.CbChromaHighlights)
        1 -> listOf(LookControl.CbSaturationShadows, LookControl.CbSaturationMidtones, LookControl.CbSaturationHighlights)
        else -> listOf(LookControl.CbBrillianceShadows, LookControl.CbBrillianceMidtones, LookControl.CbBrillianceHighlights)
    }
    listOf("Shadows", "Mid-tones", "Highlights").forEachIndexed { i, name ->
        LookControlRow(look, set, rows[i], name, 0.1f, 1, " %")
    }
}

/** colour balance rgb masks: where the shadows, mid-tones and highlights ranges fall. */
@Composable
internal fun ColorMaskRows(look: LookSettings, set: (LookSettings) -> Unit) {
    LookControlRow(look, set, LookControl.CbShadowsWeight, "Shadows fall-off", 1f, 0, " %")
    LookControlRow(look, set, LookControl.CbHighlightsWeight, "Highlights fall-off", 1f, 0, " %")
    LookControlRow(look, set, LookControl.CbMaskGreyFulcrum, "Mask middle-gray fulcrum", 0.01f, 2, " %")
    LookControlRow(look, set, LookControl.CbWhiteFulcrum, "White fulcrum", 0.01f, 2, " EV")
    LookControlRow(look, set, LookControl.CbGreyFulcrum, "Contrast gray fulcrum", 0.01f, 2, " %")
}

/** The luminance, hue and chroma controls of a way: [which] 0 shadows (lift), 1 mid-tones (power), 2 highlights (gain), 3 global (offset). */
internal fun wayControls(which: Int): Triple<LookControl, LookControl, LookControl> = when (which) {
    0 -> Triple(LookControl.CbShadowsLuminance, LookControl.CbShadowsHue, LookControl.CbShadowsChroma)
    1 -> Triple(LookControl.CbPowerLuminance, LookControl.CbPowerHue, LookControl.CbPowerChroma)
    2 -> Triple(LookControl.CbHighlightsLuminance, LookControl.CbHighlightsHue, LookControl.CbHighlightsChroma)
    else -> Triple(LookControl.CbGlobalLuminance, LookControl.CbGlobalHue, LookControl.CbGlobalChroma)
}

/** colour balance rgb "4 ways" by the range each one grades, as sliders (see [wayControls]). */
@Composable
internal fun ColorWayRows(look: LookSettings, set: (LookSettings) -> Unit, which: Int, onWheel: () -> Unit) {
    val (y, h, c) = wayControls(which)
    val hues = remember { RextoneColourScale.hueRamp() }
    val hue = look[h].toDouble()
    val chroma = remember(hue) { RextoneColourScale.chromaRamp(hue) }
    LookControlRow(look, set, y, "Luminance", 0.01f, 2, " %")
    LookControlRow(look, set, h, "Hue", 0.5f, 1, "°", hues)
    LookControlRow(look, set, c, "Chroma", 0.01f, 2, " %", chroma)
    com.rawr.camera.ui.CaptureText("Wheel", color = com.rawr.camera.ui.CaptureColors.Accent, size = 11,
        modifier = androidx.compose.ui.Modifier.clickable(onClick = onWheel).padding(vertical = 6.dp).testTag(lookEditorTag("wheel_show")))
}

/** colour equalizer in darktable's slider view: hue, saturation or brightness per node (one at a time), then its options. */
@Composable
internal fun ColorEqualizerRows(look: LookSettings, set: (LookSettings) -> Unit, which: Int, onBars: () -> Unit = {}) {
    if (which == 3) {
        LookControlRow(look, set, LookControl.EqNodePlacement, "Node placement", 0.5f, 1, "°")
        LookControlRow(look, set, LookControl.EqHueSmoothing, "Hue curve", 0.01f, 2)
        LookControlRow(look, set, LookControl.EqWhiteLevel, "White level", 0.01f, 2, " EV")
        return
    }
    val first = listOf(LookControl.EqHueRed, LookControl.EqSatRed, LookControl.EqBrightRed)[which].ordinal
    val unit = if (which == 0) "°" else " %"
    val placement = look[LookControl.EqNodePlacement].toDouble()
    EQUALIZER_NODE_NAMES.forEachIndexed { k, name ->
        val colours = if (which == 0) remember(k, placement) { RextoneColourScale.nodeHueRamp(k, placement) } else null
        LookControlRow(look, set, LookControl.entries[first + k], name, 0.5f, 1, unit, colours)
    }
    com.rawr.camera.ui.CaptureText("Bars", color = com.rawr.camera.ui.CaptureColors.Accent, size = 11,
        modifier = androidx.compose.ui.Modifier.clickable(onClick = onBars).padding(vertical = 6.dp).testTag(lookEditorTag("eq_bars_show")))
}

/** Scene colour limit: darktable colour calibration's gamut handling. */
@Composable
internal fun SceneLimitRows(look: LookSettings, set: (LookSettings) -> Unit) {
    LookControlRow(look, set, LookControl.LimitOn, "Scene colour limit")
    if (look[LookControl.LimitOn] >= 0.5f) {
        LookControlRow(look, set, LookControl.LimitGamut, "Gamut compression", 0.01f, 2)
        LookControlRow(look, set, LookControl.LimitClip, "Clip negative RGB from gamut")
    }
}
