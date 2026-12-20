package com.rawr.camera.architecture

import com.rawr.camera.model.HighlightQuickMode
import com.rawr.camera.settings.model.AutoKeyExposure
import com.rawr.camera.settings.model.CaptureSharpeningLevel
import com.rawr.camera.settings.model.AntiFlicker
import com.rawr.camera.settings.model.HighlightProtection
import com.rawr.camera.settings.model.RawrAeSettings
import com.rawr.camera.settings.model.RawrMetering

/**
 * Typed commands for the compact viewfinder rail. Highlight events edit the
 * photo or video set, whichever the current capture mode renders with.
 */
sealed interface CaptureQuickEvent {
    data class SelectDcp(val lensId: String, val file: String?) : CaptureQuickEvent
    data class PreferLensVariant(val lensId: String) : CaptureQuickEvent
    /** The user rearranged the capture-screen slots or drawers. */
    data class SetArrangement(val arrangement: com.rawr.camera.model.ControlArrangement) : CaptureQuickEvent
    data class SetLevelMeter(val enabled: Boolean) : CaptureQuickEvent
    /** The MEM places were saved, renamed or deleted. */
    data class SetMemSlots(val slots: List<com.rawr.camera.mem.MemSlot?>) : CaptureQuickEvent
    data object ToggleRawrAe : CaptureQuickEvent
    data class SetMetering(val metering: RawrMetering) : CaptureQuickEvent
    /** Any rawr AE setting; the drawer sends the whole value with one field changed. */
    data class SetRawrAe(val value: RawrAeSettings) : CaptureQuickEvent
    data class SetAntiFlicker(val value: AntiFlicker) : CaptureQuickEvent
    /** Device AE: lowest frame rate, as an autoMinFpsChoices id. */
    data class SetAutoMinFps(val id: String) : CaptureQuickEvent
    /** Device AE: brightness boost limit, as a maxPostGainChoices id. */
    data class SetMaxPostGain(val id: String) : CaptureQuickEvent
    data class SetHighlightProtection(val value: HighlightProtection) : CaptureQuickEvent
    data class SetAePriorityDisabled(val disabled: Boolean) : CaptureQuickEvent
    data class SetHighlightMode(val mode: HighlightQuickMode) : CaptureQuickEvent
    data class SetHighlightThreshold(val value: Float) : CaptureQuickEvent
    data class SetHighlightCompression(val value: Float) : CaptureQuickEvent
    data class SetDynamicRange(val level: AutoKeyExposure) : CaptureQuickEvent
    /** Look engine on: the look's Local tone level replaces the old Dynamic Range. */
    data class SetLocalTone(val level: com.rawr.camera.settings.model.LocalToneLevel) : CaptureQuickEvent
    /** Hold in the Look drawer: show the preview with the look at its defaults while true. */
    data class CompareLook(val active: Boolean) : CaptureQuickEvent
    /** Photo only; null turns capture sharpening off. */
    data class SetCaptureSharpening(val level: CaptureSharpeningLevel?) : CaptureQuickEvent
    /** Photo or video denoise, whichever the current capture mode renders with. */
    data class SetDenoise(val enabled: Boolean) : CaptureQuickEvent
}
