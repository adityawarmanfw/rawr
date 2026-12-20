package com.rawr.camera.settings.ui

import androidx.compose.runtime.Composable
import com.rawr.camera.settings.model.LookControl
import com.rawr.camera.settings.model.LookSettings
import com.rawr.camera.settings.model.SigmoidPreset
import com.rawr.camera.settings.model.withSigmoidPreset
import kotlin.math.roundToInt

// Look Editor rows for every plain slider and choice the look engine implements (LookControl), grouped
// like darktable's modules.

internal fun lookEditorTag(slug: String) = SettingsTestTags.row("LookEditor", slug)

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
    unit: String = ""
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
            decimals = decimals, value = look[c], defaultValue = c.default, unit = unit, testTag = tag,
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

/** colour balance rgb past the master sliders: per-range grading, the 4 ways, masks (each collapsed). */
@Composable
internal fun ColorBalanceExtraRows(look: LookSettings, set: (LookSettings) -> Unit) {
    CollapsibleSettingsCard("Chroma, saturation, brilliance by range", testTag = lookEditorTag("cb_ranges")) {
        LookControlRow(look, set, LookControl.CbChromaShadows, "Chroma shadows", 0.1f, 1, " %")
        LookControlRow(look, set, LookControl.CbChromaMidtones, "Chroma mid-tones", 0.1f, 1, " %")
        LookControlRow(look, set, LookControl.CbChromaHighlights, "Chroma highlights", 0.1f, 1, " %")
        LookControlRow(look, set, LookControl.CbSaturationShadows, "Saturation shadows", 0.1f, 1, " %")
        LookControlRow(look, set, LookControl.CbSaturationMidtones, "Saturation mid-tones", 0.1f, 1, " %")
        LookControlRow(look, set, LookControl.CbSaturationHighlights, "Saturation highlights", 0.1f, 1, " %")
        LookControlRow(look, set, LookControl.CbBrillianceShadows, "Brilliance shadows", 0.1f, 1, " %")
        LookControlRow(look, set, LookControl.CbBrillianceMidtones, "Brilliance mid-tones", 0.1f, 1, " %")
        LookControlRow(look, set, LookControl.CbBrillianceHighlights, "Brilliance highlights", 0.1f, 1, " %")
    }
    data class Way(val title: String, val slug: String, val y: LookControl, val h: LookControl, val c: LookControl)
    for (w in listOf(
        Way("Global offset", "cb_offset", LookControl.CbGlobalLuminance, LookControl.CbGlobalHue, LookControl.CbGlobalChroma),
        Way("Shadows lift", "cb_lift", LookControl.CbShadowsLuminance, LookControl.CbShadowsHue, LookControl.CbShadowsChroma),
        Way("Highlights gain", "cb_gain", LookControl.CbHighlightsLuminance, LookControl.CbHighlightsHue,
            LookControl.CbHighlightsChroma),
        Way("Power", "cb_power", LookControl.CbPowerLuminance, LookControl.CbPowerHue, LookControl.CbPowerChroma)
    )) {
        CollapsibleSettingsCard(w.title, testTag = lookEditorTag(w.slug)) {
            LookControlRow(look, set, w.y, "Luminance", 0.01f, 2, " %")
            LookControlRow(look, set, w.h, "Hue", 0.5f, 1, "°")
            LookControlRow(look, set, w.c, "Chroma", 0.01f, 2, " %")
        }
    }
    CollapsibleSettingsCard("Masks", testTag = lookEditorTag("cb_masks")) {
        LookControlRow(look, set, LookControl.CbShadowsWeight, "Shadows fall-off", 1f, 0, " %")
        LookControlRow(look, set, LookControl.CbMaskGreyFulcrum, "Mask middle-gray fulcrum", 0.01f, 2, " %")
        LookControlRow(look, set, LookControl.CbHighlightsWeight, "Highlights fall-off", 1f, 0, " %")
        LookControlRow(look, set, LookControl.CbWhiteFulcrum, "White fulcrum", 0.01f, 2, " EV")
        LookControlRow(look, set, LookControl.CbGreyFulcrum, "Contrast gray fulcrum", 0.01f, 2, " %")
    }
}

private val EQUALIZER_NODES = listOf("Red", "Orange", "Yellow", "Green", "Cyan", "Blue", "Lavender", "Magenta")

/** colour equalizer in darktable's slider view: hue / saturation / brightness per node, then its options. */
@Composable
internal fun ColorEqualizerRows(look: LookSettings, set: (LookSettings) -> Unit) {
    val hue = LookControl.EqHueRed.ordinal
    val sat = LookControl.EqSatRed.ordinal
    val bright = LookControl.EqBrightRed.ordinal
    CollapsibleSettingsCard("Hue", testTag = lookEditorTag("eq_hue")) {
        EQUALIZER_NODES.forEachIndexed { k, name ->
            LookControlRow(look, set, LookControl.entries[hue + k], name, 0.5f, 1, "°")
        }
    }
    CollapsibleSettingsCard("Saturation", testTag = lookEditorTag("eq_saturation")) {
        EQUALIZER_NODES.forEachIndexed { k, name ->
            LookControlRow(look, set, LookControl.entries[sat + k], name, 0.5f, 1, " %")
        }
    }
    CollapsibleSettingsCard("Brightness", testTag = lookEditorTag("eq_brightness")) {
        EQUALIZER_NODES.forEachIndexed { k, name ->
            LookControlRow(look, set, LookControl.entries[bright + k], name, 0.5f, 1, " %")
        }
    }
    CollapsibleSettingsCard("Options", testTag = lookEditorTag("eq_options")) {
        LookControlRow(look, set, LookControl.EqNodePlacement, "Node placement", 0.5f, 1, "°")
        LookControlRow(look, set, LookControl.EqHueSmoothing, "Hue curve", 0.01f, 2)
        LookControlRow(look, set, LookControl.EqWhiteLevel, "White level", 0.01f, 2, " EV")
    }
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
