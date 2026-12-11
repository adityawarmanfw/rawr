package com.rawr.camera.ui

import com.rawr.camera.model.CaptureElement

/**
 * Stable automation identifiers for the Capture screen.
 *
 * Human-readable labels rotate with orientation (`PEAK` vs `PEAKING`) and embed live
 * values, so UI tests must match on these tags instead of text or contentDescription.
 * Tags are constant across orientation and state. Adding a tag never changes visuals.
 */
object CaptureTestTags {
    const val VIEWFINDER = "capture_viewfinder"
    const val LEVEL_METER = "capture_level_meter"
    const val DCP_PROFILE = "capture_dcp_profile"
    fun dcpOption(file: String?): String = "capture_dcp_${file ?: "default"}"
    const val SHUTTER = "capture_shutter"
    const val VIDEO_RECORD = "capture_video_record"
    const val VIDEO_RECORD_TIMER = "capture_video_record_timer"
    const val VIDEO_AUDIO_METER = "capture_video_audio_meter"
    const val VIDEO_RECORD_DROPS = "capture_video_record_drops"
    val VIDEO_FPS = element(CaptureElement.VideoFps)
    val VIDEO_RESOLUTION = element(CaptureElement.VideoResolution)
    const val VIDEO_TIMING_MONITOR = "capture_video_timing_monitor"
    const val THUMBNAIL = "capture_thumbnail"
    const val THUMBNAIL_PROCESSING = "capture_thumbnail_processing"
    const val THUMBNAIL_SUCCESS = "capture_thumbnail_success"
    const val TOPBAR_JPEG = "capture_topbar_jpeg"
    const val TOPBAR_VIDEO_RESOLUTION = "capture_topbar_video_resolution"
    const val TOPBAR_VIDEO_LOG = "topbar_video_log"
    const val TOPBAR_VIDEO_FPS = "capture_topbar_video_fps"
    const val MODE_SELECTOR = "capture_mode_selector"
    const val TOPBAR_SELF_TIMER = "capture_topbar_self_timer"
    const val TOPBAR_FLASH = "capture_topbar_flash"
    const val TOPBAR_ASPECT = "capture_topbar_aspect"
    const val FLASH_PANEL = "capture_flash_panel"
    const val SELF_TIMER_COUNTDOWN = "capture_self_timer_countdown"
    const val BRACKET_HOLD_NOTICE = "bracket_hold_notice"
    const val LENS_UNAVAILABLE_NOTICE = "capture_lens_unavailable_notice"
    const val PROFILE_ERROR_NOTICE = "capture_profile_error_notice"
    const val TOPBAR_MONITOR = "capture_topbar_monitor"
    const val TOPBAR_SETTINGS = "capture_topbar_settings"

    const val EXPOSURE_SCRUB_SHUTTER = "capture_exposure_scrub_shutter"
    const val EXPOSURE_SCRUB_ISO = "capture_exposure_scrub_iso"
    const val EXPOSURE_SCRUB_EV = "capture_exposure_scrub_ev"
    const val FOCUS_MODE_BAR = "capture_focus_mode_bar"
    const val FOCUS_SCRUB = "capture_focus_scrub"
    const val AF_TARGET = "capture_af_target"
    const val FACE_BOXES = "capture_face_boxes"
    const val SPOT_AE_TARGET = "capture_spot_ae_target"
    const val WB_PANEL = "capture_wb_panel"
    const val ASPECT_PANEL = "capture_aspect_panel"
    const val WB_PICK_HINT = "capture_wb_pick_hint"
    const val MONITOR_PANEL = "capture_monitor_panel"
    const val EXPOSURE_MONITOR = "capture_exposure_monitor"
    const val LENS_RAIL = "capture_lens_rail"
    const val LENS_VARIANTS = "capture_lens_variants"
    val WB_BUTTON = element(CaptureElement.WhiteBalance)
    val FOCUS_BUTTON = element(CaptureElement.Focus)
    val EXPOSURE_MODE_BUTTON = element(CaptureElement.ExposureMode)
    val VIEWFINDER_CONTROLS = element(CaptureElement.ViewfinderStrip)
    const val TOP_DRAWER_OPEN = "capture_top_drawer_open"
    const val BOTTOM_DRAWER_OPEN = "capture_bottom_drawer_open"
    const val TOP_DRAWER = "capture_top_drawer"
    const val BOTTOM_DRAWER = "capture_bottom_drawer"
    const val BOTTOM_DRAWER_HANDLE = "capture_bottom_drawer_handle"
    const val LOOK_DRAWER = "capture_look_drawer"
    const val LOOK_STRIP = "capture_look_strip"
    /** Every placeable element, wherever it sits. */
    fun element(element: CaptureElement): String = "capture_element_${element.id}"
    /** A row of the tray: drag it up or down while customizing. */
    fun trayRow(row: com.rawr.camera.model.TrayRow): String = "capture_tray_row_${row.id}"
    fun editSlot(slot: com.rawr.camera.model.ControlSlot): String = "capture_edit_slot_${slot.id}"
    fun choiceId(element: CaptureElement?): String = "choice_${element?.id ?: "empty"}"
    fun editChoice(element: CaptureElement?): String = panelItem(choiceId(element))
    fun drawerPage(page: com.rawr.camera.model.DrawerPage): String = "capture_drawer_page_${page.id}"
    const val EDIT_PANEL = "capture_edit_panel"
    const val EDIT_DONE = "capture_edit_done"
    const val EDIT_RESET = "capture_edit_reset"
    const val EDIT_UNDO = "capture_edit_undo"
    fun panelItem(id: String) = "capture_panel_$id"
    const val PARAM_ROW = "capture_param_row"
    const val PARAM_WB = "capture_param_wb"
    const val PARAM_SS = "capture_param_ss"
    const val PARAM_ISO = "capture_param_iso"
    const val PARAM_EV = "capture_param_ev"
    const val PARAM_FOCUS = "capture_param_focus"
    val MULTIFRAME_BUTTON = element(CaptureElement.Multiframe)
    val FILM_SIM_BUTTON = element(CaptureElement.FilmSim)



    fun lens(lensId: String): String = "capture_lens_$lensId"

    fun captureMode(mode: String): String = "capture_mode_$mode"

    fun exposureMode(mode: String): String = "capture_exposure_mode_$mode"

    fun focusMode(mode: String): String = "capture_focus_mode_$mode"

    fun faceBox(index: Int): String = "capture_face_box_$index"

    fun whiteBalance(mode: String): String = "capture_wb_$mode"

    fun scope(type: String): String = "capture_scope_$type"

    fun scopeCard(type: String): String = "capture_scope_card_$type"

    fun renderProfile(id: String): String = "capture_render_profile_$id"

    fun toneScrub(label: String): String = "capture_tone_scrub_$label"
}
