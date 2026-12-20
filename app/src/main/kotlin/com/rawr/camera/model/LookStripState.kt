package com.rawr.camera.model

import com.rawr.camera.settings.model.LocalToneLevel
import com.rawr.camera.settings.model.LookSettings
import com.rawr.camera.settings.model.LookTonemap

/**
 * The compact strip for the look engine (plain version): the same few look controls the Look Editor has, in three
 * sections. Keys are the strip's own; [applyLookStrip] writes them back.
 */
internal const val LOOK_STRIP_EXPOSURE_KEY = "renderExposure"
private const val LOCAL_TONE = "localTone"
private const val LOCAL_TONE_AUTO = "localToneAuto"
private const val DEHAZE_ON = "dehazeOn"

private fun param(
    key: String, label: String, value: Float, default: Float, min: Float, max: Float, step: Float, decimals: Int,
    signed: Boolean = false, unit: String = ""
): FilmSimQuickParam {
    val shown = formatFilmStripValue(value, if (signed) -1f else 0f, decimals)
    return FilmSimQuickParam(
        key = key, shortLabel = label, value = value, defaultValue = default, minimum = min, maximum = max,
        step = step, decimals = decimals, displayValue = shown + unit,
        isDefault = kotlin.math.abs(value - default) < 0.5f * step, displayDecimals = decimals, unit = unit
    )
}

internal fun lookStripState(look: LookSettings, renderExposureTenths: Int, label: String): FilmSimQuickState {
    val ev = TonemapCatalog.renderExposure
    val d = LookSettings()
    val params = LinkedHashMap<String, FilmSimQuickParam>()
    val light = mutableListOf<FilmStripItem>()
    val tone = mutableListOf<FilmStripItem>()
    val colour = mutableListOf<FilmStripItem>()
    val local = mutableListOf<FilmStripItem>()
    fun add(into: MutableList<FilmStripItem>, p: FilmSimQuickParam) {
        params[p.key] = p
        into += FilmStripItem.Numeric(p.key)
    }
    add(light, param(LOOK_STRIP_EXPOSURE_KEY, ev.shortLabel, renderExposureTenths / 10f, ev.defaultValue, ev.minimum,
        ev.maximum, ev.step, ev.decimals, signed = true))
    light += FilmStripItem.Discrete(LOCAL_TONE)
    light += FilmStripItem.Flag(DEHAZE_ON)
    add(light, param("dehaze", "STRENGTH", look.dehaze * 100f, d.dehaze * 100f, 0f, 100f, 0.5f, 1, unit = "%"))
    local += FilmStripItem.Flag(LOCAL_TONE_AUTO)
    add(local, param("localToneRange", "RANGE", look.localToneTarget, d.localToneTarget, LookSettings.DR_TARGET_MIN,
        LookSettings.DR_TARGET_MAX, 0.05f, 2, unit = " EV"))
    add(local, param("localToneShadows", "SHADOWS", look.localToneShadows, 0f, -100f, 100f, 0.5f, 1, signed = true))
    add(local, param("localToneHighlights", "HIGHLIGHTS", look.localToneHighlights, 0f, -100f, 100f, 0.5f, 1, signed = true))
    add(local, param("localToneDetail", "CONTRAST", look.localToneDetail, 0f, -100f, 100f, 0.5f, 1, signed = true))
    when (look.tonemap) {
        LookTonemap.Sigmoid -> {
            add(tone, param("sigmoidContrast", "CONTRAST", look.sigmoidContrast, d.sigmoidContrast, 0.1f, 10f, 0.01f, 2))
            add(tone, param("sigmoidSkew", "SKEW", look.sigmoidSkew, d.sigmoidSkew, -1f, 1f, 0.01f, 2, signed = true))
        }
        LookTonemap.Filmic -> {
            add(tone, param("filmicContrast", "CONTRAST", look.filmicContrast, d.filmicContrast, 0f, 5f, 0.01f, 2))
            add(tone, param("filmicWhite", "WHITE", look.filmicWhite, d.filmicWhite, 0.1f, 16f, 0.01f, 2))
            add(tone, param("filmicBlack", "BLACK", look.filmicBlack, d.filmicBlack, -16f, -0.1f, 0.01f, 2, signed = true))
        }
        else -> Unit
    }
    add(colour, param("chroma", "CHROMA", look.chroma, 0f, -100f, 100f, 1f, 0, signed = true))
    add(colour, param("vibrance", "VIBRANCE", look.vibrance, 0f, -100f, 100f, 1f, 0, signed = true))
    add(colour, param("saturation", "SATURATION", look.saturation, 0f, -100f, 100f, 1f, 0, signed = true))
    add(colour, param("brilliance", "BRILLIANCE", look.brilliance, 0f, -100f, 100f, 1f, 0, signed = true))
    if (look.lookLutId != null) {
        add(colour, param("lookLutStrength", "LUT", look.lookLutStrength * 100f, 100f, 0f, 100f, 1f, 0, unit = "%"))
    }
    fun section(key: String, name: String, items: List<FilmStripItem>) =
        FilmSimQuickSection(key, name, listOf(FilmSimQuickSubsection(key, name, items)))
    val sections = listOf(section("light", "LIGHT", light), section("local", "LOCAL TONE", local)) +
        (if (tone.isEmpty()) emptyList() else listOf(section("tone", "TONE", tone))) +
        section("colour", "COLOUR", colour)
    val levels = LocalToneLevel.entries
    return FilmSimQuickState(
        activePresetName = label, selectedPresetId = null,
        modified = renderExposureTenths != 0 || params.values.any { !it.isDefault } || look.localToneLevel != d.localToneLevel || look.dehazeOn,
        sections = sections, params = params,
        // The presets, then Custom (the numbers match none of them).
        discretes = mapOf(LOCAL_TONE to FilmSimQuickDiscrete(LOCAL_TONE, "LOCAL", levels.map { it.label } + "Custom",
            look.localToneLevel?.ordinal ?: levels.size)),
        flags = mapOf(
            LOCAL_TONE_AUTO to FilmSimQuickFlag(LOCAL_TONE_AUTO, "AUTO", look.localToneAuto),
            DEHAZE_ON to FilmSimQuickFlag(DEHAZE_ON, "DEHAZE", look.dehazeOn)
        )
    )
}

/** The look with strip control [key] set to [value] (null: back to its default). Exposure is not a look field. */
internal fun applyLookStrip(look: LookSettings, key: String, value: Float?): LookSettings {
    val d = LookSettings()
    fun v(default: Float) = value ?: default
    return when (key) {
        "dehaze" -> look.copy(dehaze = (v(d.dehaze * 100f) / 100f).coerceIn(0f, 1f))
        "sigmoidContrast" -> look.copy(sigmoidContrast = v(d.sigmoidContrast).coerceIn(0.1f, 10f))
        "sigmoidSkew" -> look.copy(sigmoidSkew = v(d.sigmoidSkew).coerceIn(-1f, 1f))
        "filmicContrast" -> look.copy(filmicContrast = v(d.filmicContrast).coerceIn(0f, 5f))
        "filmicWhite" -> look.copy(filmicWhite = v(d.filmicWhite).coerceIn(0.1f, 16f))
        "filmicBlack" -> look.copy(filmicBlack = v(d.filmicBlack).coerceIn(-16f, -0.1f))
        "chroma" -> look.copy(chroma = v(0f).coerceIn(-100f, 100f))
        "vibrance" -> look.copy(vibrance = v(0f).coerceIn(-100f, 100f))
        "saturation" -> look.copy(saturation = v(0f).coerceIn(-100f, 100f))
        "brilliance" -> look.copy(brilliance = v(0f).coerceIn(-100f, 100f))
        "localToneRange" -> look.copy(localToneTarget = LookSettings.normaliseTarget(v(d.localToneTarget)))
        "localToneShadows" -> look.copy(localToneShadows = v(0f).coerceIn(-100f, 100f))
        "localToneHighlights" -> look.copy(localToneHighlights = v(0f).coerceIn(-100f, 100f))
        "localToneDetail" -> look.copy(localToneDetail = v(0f).coerceIn(-100f, 100f))
        "lookLutStrength" -> look.copy(lookLutStrength = (v(100f) / 100f).coerceIn(0f, 1f))
        else -> look
    }
}

/** The look with strip flag [key] set: Local tone's Automatic, or the Dehaze switch. */
internal fun applyLookStripFlag(look: LookSettings, key: String, enabled: Boolean): LookSettings = when (key) {
    LOCAL_TONE_AUTO -> look.copy(localToneAuto = enabled)
    DEHAZE_ON -> look.copy(dehazeOn = enabled)
    else -> look
}

internal fun applyLookStripChoice(look: LookSettings, key: String, index: Int): LookSettings =
    if (key == LOCAL_TONE) LocalToneLevel.entries.getOrNull(index)?.let(look::withLocalTone) ?: look else look

/** Tonemaps the strip offers as its tabs; Technical LUT needs a LUT choice, so it stays in the Look Editor. */
internal val LookStripTonemaps: List<LookTonemap> = LookTonemap.entries.filter { it != LookTonemap.TechnicalLut }
