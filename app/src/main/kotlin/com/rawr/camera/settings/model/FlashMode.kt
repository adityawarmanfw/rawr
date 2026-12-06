package com.rawr.camera.settings.model

/**
 * Flash for stills. The ordinal is what the camera runs (0 off, 1 auto, 2 on, 3 torch). Torch keeps the LED lit,
 * so every frame is lit alike and merge keeps working; auto and on fire the flash for one fresh frame.
 */
enum class FlashMode(val label: String) {
    Off("Off"),
    Auto("Auto"),
    On("On"),
    Torch("Torch");

    /** The still fires the flash, so it is one fresh frame (merge sits it out). */
    val firesFlash: Boolean get() = this == Auto || this == On
}
