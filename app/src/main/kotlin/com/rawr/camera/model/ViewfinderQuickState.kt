package com.rawr.camera.model

import com.rawr.camera.settings.model.AntiFlicker
import com.rawr.camera.settings.model.HighlightProtection
import com.rawr.camera.settings.model.RawrAeSettings
import com.rawr.camera.settings.model.RawrMetering
import com.rawr.camera.settings.model.SettingsValues

/** Highlight reconstruction as the viewfinder rail presents it: off, or one of the two methods. */
enum class HighlightQuickMode { Off, Propagation, Opposed }

/** Photo or video highlight reconstruction, whichever the current capture mode renders with. */
data class HighlightQuickState(
    val mode: HighlightQuickMode = HighlightQuickMode.Off,
    val threshold: Float = HIGHLIGHT_THRESHOLD_DEFAULT,
    val compression: Float = PHOTO_HIGHLIGHT_COMPRESSION_DEFAULT,
    val compressionDefault: Float = PHOTO_HIGHLIGHT_COMPRESSION_DEFAULT
)

data class DcpQuickState(
    val lensId: String,
    val profiles: List<com.rawr.camera.settings.model.LensDcp>,
    val selectedFile: String?
)

/** The camera's own auto exposure settings, as Settings > Auto Exposure edits them. */
data class DeviceAeQuickState(
    /** Lowest frame rate the camera's AE may drop to; a [com.rawr.camera.settings.model.SettingsCapabilities.autoMinFpsChoices] id. */
    val autoMinFpsId: String = "fps.12",
    /** Brightness boost limit; a [com.rawr.camera.settings.model.SettingsCapabilities.maxPostGainChoices] id. */
    val maxPostGainId: String = "gain.200",
    val highlightProtection: HighlightProtection = HighlightProtection.High,
    /** True: locking shutter or ISO enters full Manual instead of shutter/ISO priority. */
    val aePriorityDisabled: Boolean = false
) {
    /** The roll-off above the limit only exists when the boost is limited below 1x. */
    val boostLimited: Boolean get() = maxPostGainId != "gain.100"
}

/** The look engine's Local tone on the capture screen: the preset the look's numbers are, or null (Custom). */
data class LocalToneQuick(val level: com.rawr.camera.settings.model.LocalToneLevel?) {
    val label: String get() = level?.label ?: "Custom"
    /** The next preset a tap picks: after Strong or Custom comes Off. */
    fun next(): com.rawr.camera.settings.model.LocalToneLevel {
        val all = com.rawr.camera.settings.model.LocalToneLevel.entries
        return level?.let { all.getOrNull(it.ordinal + 1) } ?: all.first()
    }
}

/** Capture-screen projection of the settings the elements and drawers edit, and of the user's arrangement. */
data class ViewfinderQuickState(
    /** Every rawr AE setting; [RawrAeSettings.enabled] false means the camera's own AE runs. */
    val rawrAe: RawrAeSettings = RawrAeSettings(enabled = false),
    val deviceAe: DeviceAeQuickState = DeviceAeQuickState(),
    /** Applies to both auto exposures. */
    val antiFlicker: AntiFlicker = AntiFlicker.Auto,
    val highlight: HighlightQuickState = HighlightQuickState(),
    /** Photo or video lift, whichever the current capture mode renders with. */
    val dynamicRange: com.rawr.camera.settings.model.AutoKeyExposure = com.rawr.camera.settings.model.AutoKeyExposure.Off,
    /** The look's Local tone while the look engine is on (it replaces [dynamicRange]); null otherwise. */
    val localTone: LocalToneQuick? = null,
    /** Photo only; null is off. */
    val captureSharpening: com.rawr.camera.settings.model.CaptureSharpeningLevel? = null,
    /** Photo or video denoise, whichever the current capture mode renders with. */
    val denoise: Boolean = false,
    val dcps: List<DcpQuickState> = emptyList(),
    val levelMeterEnabled: Boolean = false,
    /** Recording locks the rail like it locks the render profile. */
    val locked: Boolean = false,
    val lensVariants: Map<String, String> = emptyMap(),
    val arrangement: ControlArrangement = ControlArrangement.Default,
    /** The saved MEM places. */
    val memSlots: List<com.rawr.camera.mem.MemSlot?> = emptyList()
) {
    val rawrAeEnabled: Boolean get() = rawrAe.enabled
    val metering: RawrMetering get() = rawrAe.metering
}

internal const val HIGHLIGHT_THRESHOLD_DEFAULT = 1f
internal const val PHOTO_HIGHLIGHT_COMPRESSION_DEFAULT = 45f
internal const val VIDEO_HIGHLIGHT_COMPRESSION_DEFAULT = 100f

internal fun SettingsValues.toViewfinderQuickState(
    deviceDefaults: List<com.rawr.camera.settings.model.LensProfile> = emptyList()
): ViewfinderQuickState {
    val enabled = if (isVideo) videoHighlightEnabled else photoHighlightEnabled
    val method = if (isVideo) videoHighlightMethod else photoHighlightMethod
    val compressionDefault =
        if (isVideo) VIDEO_HIGHLIGHT_COMPRESSION_DEFAULT else PHOTO_HIGHLIGHT_COMPRESSION_DEFAULT
    return ViewfinderQuickState(
        lensVariants = lensVariants,
        arrangement = controlArrangement,
        memSlots = memSlots,
        dcps = (lensProfiles ?: deviceDefaults).map { DcpQuickState(it.name, it.image.availableDcps, it.image.dcp?.file) },
        levelMeterEnabled = levelMeterEnabled,
        rawrAe = rawrAe,
        deviceAe = DeviceAeQuickState(autoMinFpsId, maxPostGainId, highlightProtection, aePriorityDisabled),
        antiFlicker = antiFlicker,
        dynamicRange = if (isVideo) videoAutoKeyExposure else autoKeyExposure,
        localTone = if (lookEngineEnabled) LocalToneQuick(effectiveLook().localToneLevel) else null,
        captureSharpening = photoCaptureSharpeningLevel.takeIf { photoCaptureSharpeningEnabled },
        denoise = if (isVideo) videoDenoiseEnabled else photoDenoise is com.rawr.camera.settings.model.DenoiseConfig.Wavelet,
        highlight = HighlightQuickState(
            mode = when {
                !enabled -> HighlightQuickMode.Off
                method == 1 -> HighlightQuickMode.Opposed
                else -> HighlightQuickMode.Propagation
            },
            threshold = if (isVideo) videoHighlightThreshold else photoHighlightThreshold,
            compression = if (isVideo) videoHighlightCompression else photoHighlightCompression,
            compressionDefault = compressionDefault
        )
    )
}
