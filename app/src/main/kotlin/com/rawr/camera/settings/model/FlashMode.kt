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
    Torch("Torch")
}
