package com.rawr.camera.settings.model

/**
 * Flash for stills. The ordinal is what the camera runs (0 off, 1 auto, 2 on, 3 torch). Torch keeps the LED lit,
 * so every frame is lit alike and merge keeps working; auto and on fire the strobe, and with multiframe the camera
 * takes a burst of flash-lit frames that merge (native, `prepareFlashBurst`).
 */
enum class FlashMode(val label: String) {
    Off("Off"),
    Auto("Auto"),
    On("On"),
    Torch("Torch");

    /** What a tap on the flash button chooses next: Off, On, Auto, then Off again. A lit torch is left for Off. */
    fun tapped(): FlashMode = when (this) {
        Off -> On
        On -> Auto
        Auto, Torch -> Off
    }

    /** What a long press on the flash button chooses: the torch, or Off when it is already lit. */
    fun longPressed(): FlashMode = if (this == Torch) Off else Torch
}
