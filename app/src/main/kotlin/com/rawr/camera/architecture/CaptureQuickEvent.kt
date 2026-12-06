package com.rawr.camera.architecture

import com.rawr.camera.model.HighlightQuickMode
import com.rawr.camera.settings.model.AutoKeyExposure
import com.rawr.camera.settings.model.CaptureSharpeningLevel
import com.rawr.camera.settings.model.RawrMetering

/**
 * Typed commands for the compact viewfinder rail. Highlight events edit the
 * photo or video set, whichever the current capture mode renders with.
 */
sealed interface CaptureQuickEvent {
    data class SelectDcp(val lensId: String, val file: String?) : CaptureQuickEvent
    data class PreferLensVariant(val lensId: String) : CaptureQuickEvent
    data object ToggleRawrAe : CaptureQuickEvent
    data class SetMetering(val metering: RawrMetering) : CaptureQuickEvent
    data class SetHighlightMode(val mode: HighlightQuickMode) : CaptureQuickEvent
    data class SetHighlightThreshold(val value: Float) : CaptureQuickEvent
    data class SetHighlightCompression(val value: Float) : CaptureQuickEvent
    data class SetDynamicRange(val level: AutoKeyExposure) : CaptureQuickEvent
    /** Photo only; null turns capture sharpening off. */
    /** Hold in the Look drawer: show the preview with the look at its defaults while true. */
    data class CompareLook(val active: Boolean) : CaptureQuickEvent
    data class SetCaptureSharpening(val level: CaptureSharpeningLevel?) : CaptureQuickEvent
}
