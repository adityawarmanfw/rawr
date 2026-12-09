package com.rawr.camera.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * A control the user can place in a [ControlSlot]. Each element is one button: what it shows and what tap,
 * hold and double tap do is defined once, wherever it sits. [photo] and [video] say in which capture modes
 * the element is offered.
 */
enum class CaptureElement(val id: String, val label: String, val photo: Boolean = true, val video: Boolean = true) {
    ExposureMode("exposure_mode", "Exposure mode"),
    ViewfinderStrip("viewfinder_strip", "Viewfinder controls"),
    WhiteBalance("white_balance", "White balance"),
    Focus("focus", "Focus"),
    Multiframe("multiframe", "Multiframe", video = false),
    FilmSim("film_sim", "Film simulation", video = false),
    VideoResolution("video_resolution", "Video resolution", photo = false),
    VideoFps("video_fps", "Frame rate", photo = false),
    AeMode("ae_mode", "Auto exposure"),
    Metering("metering", "Metering"),
    Highlights("highlights", "Highlights"),
    DynamicRange("dynamic_range", "Dynamic range"),
    Sharpening("sharpening", "Capture sharpening", video = false),
    DcpProfile("dcp_profile", "DCP profile", video = false),
    Grid("grid", "Grid"),
    LevelMeter("level_meter", "Level"),
    Monitoring("monitoring", "Monitoring"),
    Minimal("minimal", "Minimal controls"),
    QuickControls("quick_controls", "Top drawer"),
    Look("look", "Bottom drawer");

    fun availableIn(mode: CaptureMode): Boolean = if (mode == CaptureMode.Photo) photo else video

    companion object {
        fun fromId(id: String): CaptureElement? = entries.firstOrNull { it.id == id }
        fun availableIn(mode: CaptureMode): List<CaptureElement> = entries.filter { it.availableIn(mode) }
    }
}

/**
 * The assignable places on the capture screen. The camera row flanks the lens rail; the shutter cluster holds up
 * to two buttons on each side of the shutter, top to bottom.
 */
enum class ControlSlot(val id: String, val label: String) {
    CameraRowStart("camera_row_start", "Left of the lenses"),
    CameraRowEnd("camera_row_end", "Right of the lenses"),
    ShutterLeftTop("shutter_left_top", "Shutter, upper left"),
    ShutterLeftBottom("shutter_left_bottom", "Shutter, lower left"),
    ShutterRightTop("shutter_right_top", "Shutter, upper right"),
    ShutterRightBottom("shutter_right_bottom", "Shutter, lower right");

    companion object {
        val ShutterCluster = listOf(ShutterLeftTop, ShutterLeftBottom, ShutterRightTop, ShutterRightBottom)
        fun fromId(id: String): ControlSlot? = entries.firstOrNull { it.id == id }
    }
}

/** A page of the capture drawers. */
enum class DrawerPage(val id: String, val label: String) {
    Exposure("exposure", "Exposure"),
    Image("image", "Image"),
    Tools("tools", "Tools"),
    Look("look", "Look");

    companion object {
        fun fromId(id: String): DrawerPage? = entries.firstOrNull { it.id == id }
    }
}

/**
 * The capture screen's accent: what active controls glow in, and everything else marked on, selected or changed.
 * [argb] is a packed 0xAARRGGBB colour.
 */
enum class GlowColor(val id: String, val label: String, val argb: Long) {
    Ember("ember", "Ember", 0xFFEA5A43),
    /** The deep pure red of a classic camera badge. */
    SignalRed("signal_red", "Signal red", 0xFFE3000F),
    Coral("coral", "Coral", 0xFFFF7F66),
    Orange("orange", "Orange", 0xFFFF8A1F),
    Amber("amber", "Amber", 0xFFF2A93B),
    Yellow("yellow", "Yellow", 0xFFF5D547),
    Lime("lime", "Lime", 0xFFB5D94A),
    Green("green", "Green", 0xFF3FBF6A),
    Mint("mint", "Mint", 0xFF4FD1A5),
    Teal("teal", "Teal", 0xFF2EC4C4),
    Sky("sky", "Sky", 0xFF55B4F0),
    Blue("blue", "Blue", 0xFF4A7BF7),
    Violet("violet", "Violet", 0xFFA98BF5),
    Magenta("magenta", "Magenta", 0xFFE255C9),
    Rose("rose", "Rose", 0xFFF07AA8),
    White("white", "White", 0xFFF2F2F2);

    companion object {
        fun fromId(id: String?): GlowColor? = entries.firstOrNull { it.id == id }
    }
}

/** The two drawers: one pulled down from the top of the viewfinder, one swiped up over the shutter controls. */
enum class DrawerEdge { Top, Bottom }

/**
 * Which element sits in which slot, per capture mode, and which pages each drawer holds. An element sits in at
 * most one slot per mode, and a page in at most one drawer; empty slots and drawers are allowed.
 *
 * Also how the controls look: the [glow] colour (the capture screen's accent), whether each lens's variants share
 * one rail button ([groupLenses]), whether the parameter row over the bottom of the viewfinder shows
 * ([viewfinderControls]), whether the ruler row under the lenses shows ([sliders]), and [minimal], which strips the
 * screen down to the viewfinder, lenses, shutter and thumbnail.
 */
data class ControlArrangement(
    val photo: Map<ControlSlot, CaptureElement> = DefaultPhoto,
    val video: Map<ControlSlot, CaptureElement> = DefaultVideo,
    val topDrawer: List<DrawerPage> = DefaultTopDrawer,
    val bottomDrawer: List<DrawerPage> = DefaultBottomDrawer,
    val glow: GlowColor = GlowColor.Ember,
    val groupLenses: Boolean = true,
    val viewfinderControls: Boolean = false,
    val sliders: Boolean = true,
    val minimal: Boolean = false
) {
    fun slots(mode: CaptureMode): Map<ControlSlot, CaptureElement> = if (mode == CaptureMode.Photo) photo else video

    fun element(mode: CaptureMode, slot: ControlSlot): CaptureElement? = slots(mode)[slot]

    /** The slot [element] sits in for [mode], if any. */
    fun slotOf(mode: CaptureMode, element: CaptureElement): ControlSlot? =
        slots(mode).entries.firstOrNull { it.value == element }?.key

    /**
     * Puts [element] in [slot] for [mode]; null empties the slot. An element already placed elsewhere swaps
     * places with whatever was in [slot], so nothing is lost by a move.
     */
    fun assign(mode: CaptureMode, slot: ControlSlot, element: CaptureElement?): ControlArrangement {
        if (element != null && !element.availableIn(mode)) return this
        val current = slots(mode).toMutableMap()
        val displaced = current[slot]
        val from = element?.let { slotOf(mode, it) }
        if (element == null) current.remove(slot) else current[slot] = element
        if (from != null && from != slot) {
            if (displaced != null) current[from] = displaced else current.remove(from)
        }
        return if (mode == CaptureMode.Photo) copy(photo = current) else copy(video = current)
    }

    fun pages(edge: DrawerEdge): List<DrawerPage> = if (edge == DrawerEdge.Top) topDrawer else bottomDrawer

    fun drawerOf(page: DrawerPage): DrawerEdge? = when (page) {
        in topDrawer -> DrawerEdge.Top
        in bottomDrawer -> DrawerEdge.Bottom
        else -> null
    }

    /** Moves [page] to the end of [edge]'s drawer; null takes it out of both drawers. */
    fun movePage(page: DrawerPage, edge: DrawerEdge?): ControlArrangement {
        val top = topDrawer - page
        val bottom = bottomDrawer - page
        return when (edge) {
            DrawerEdge.Top -> copy(topDrawer = top + page, bottomDrawer = bottom)
            DrawerEdge.Bottom -> copy(topDrawer = top, bottomDrawer = bottom + page)
            null -> copy(topDrawer = top, bottomDrawer = bottom)
        }
    }

    fun encode(): String = JSONObject()
        .put("version", 1)
        .put("photo", encodeSlots(photo))
        .put("video", encodeSlots(video))
        .put("top", JSONArray(topDrawer.map { it.id }))
        .put("bottom", JSONArray(bottomDrawer.map { it.id }))
        .put("glow", glow.id)
        .put("groupLenses", groupLenses)
        .put("viewfinderControls", viewfinderControls)
        .put("sliders", sliders)
        .put("minimal", minimal)
        .toString()

    companion object {
        val DefaultPhoto = mapOf(
            ControlSlot.CameraRowStart to CaptureElement.WhiteBalance,
            ControlSlot.CameraRowEnd to CaptureElement.Focus,
            ControlSlot.ShutterLeftTop to CaptureElement.ExposureMode,
            ControlSlot.ShutterLeftBottom to CaptureElement.ViewfinderStrip,
            ControlSlot.ShutterRightTop to CaptureElement.Multiframe,
            ControlSlot.ShutterRightBottom to CaptureElement.FilmSim
        )
        val DefaultVideo = mapOf(
            ControlSlot.CameraRowStart to CaptureElement.WhiteBalance,
            ControlSlot.CameraRowEnd to CaptureElement.Focus,
            ControlSlot.ShutterLeftTop to CaptureElement.ExposureMode,
            ControlSlot.ShutterLeftBottom to CaptureElement.ViewfinderStrip,
            ControlSlot.ShutterRightTop to CaptureElement.VideoResolution,
            ControlSlot.ShutterRightBottom to CaptureElement.VideoFps
        )
        val DefaultTopDrawer = listOf(DrawerPage.Exposure, DrawerPage.Image, DrawerPage.Tools)
        val DefaultBottomDrawer = listOf(DrawerPage.Look)
        val Default = ControlArrangement()

        /** Unknown ids and elements not offered in a mode are dropped; anything unreadable gives the default. */
        fun decode(json: String?): ControlArrangement {
            if (json.isNullOrBlank()) return Default
            return runCatching {
                val root = JSONObject(json)
                val photo = decodeSlots(root.optJSONObject("photo"), CaptureMode.Photo)
                val video = decodeSlots(root.optJSONObject("video"), CaptureMode.Video)
                val top = decodePages(root.optJSONArray("top")) ?: DefaultTopDrawer
                val bottom = (decodePages(root.optJSONArray("bottom")) ?: DefaultBottomDrawer).filterNot { it in top }
                ControlArrangement(
                    photo, video, top, bottom,
                    glow = GlowColor.fromId(root.optString("glow")) ?: GlowColor.Ember,
                    groupLenses = root.optBoolean("groupLenses", true),
                    viewfinderControls = root.optBoolean("viewfinderControls", false),
                    sliders = root.optBoolean("sliders", true),
                    minimal = root.optBoolean("minimal", false)
                )
            }.getOrDefault(Default)
        }

        private fun encodeSlots(slots: Map<ControlSlot, CaptureElement>) = JSONObject().apply {
            slots.forEach { (slot, element) -> put(slot.id, element.id) }
        }

        private fun decodeSlots(json: JSONObject?, mode: CaptureMode): Map<ControlSlot, CaptureElement> {
            if (json == null) return if (mode == CaptureMode.Photo) DefaultPhoto else DefaultVideo
            val result = linkedMapOf<ControlSlot, CaptureElement>()
            json.keys().forEach { key ->
                val slot = ControlSlot.fromId(key) ?: return@forEach
                val element = CaptureElement.fromId(json.optString(key)) ?: return@forEach
                if (element.availableIn(mode) && element !in result.values) result[slot] = element
            }
            return result
        }

        private fun decodePages(json: JSONArray?): List<DrawerPage>? {
            if (json == null) return null
            return (0 until json.length()).mapNotNull { DrawerPage.fromId(json.optString(it)) }.distinct()
        }
    }
}
