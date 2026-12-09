package com.rawr.camera.model

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class ControlArrangementTest {
    private val photo = CaptureMode.Photo
    private val video = CaptureMode.Video

    @Test fun defaultsKeepTodaysButtons() {
        val a = ControlArrangement.Default
        assertEquals(CaptureElement.ExposureMode, a.element(photo, ControlSlot.ShutterLeftTop))
        assertEquals(CaptureElement.FilmSim, a.element(photo, ControlSlot.ShutterRightBottom))
        assertEquals(CaptureElement.VideoFps, a.element(video, ControlSlot.ShutterRightBottom))
        assertEquals(CaptureElement.WhiteBalance, a.element(video, ControlSlot.CameraRowStart))
        assertEquals(listOf(DrawerPage.Exposure, DrawerPage.Image, DrawerPage.Tools), a.topDrawer)
        assertEquals(listOf(DrawerPage.Look), a.bottomDrawer)
    }

    @Test fun placingAnElementThatSitsElsewhereSwapsTheTwoSlots() {
        val a = ControlArrangement.Default.assign(photo, ControlSlot.ShutterLeftTop, CaptureElement.FilmSim)
        assertEquals(CaptureElement.FilmSim, a.element(photo, ControlSlot.ShutterLeftTop))
        assertEquals(CaptureElement.ExposureMode, a.element(photo, ControlSlot.ShutterRightBottom))
        // Video is a separate arrangement.
        assertEquals(ControlArrangement.DefaultVideo, a.video)
    }

    @Test fun placingIntoAnEmptySlotMovesTheElement() {
        val emptied = ControlArrangement.Default.assign(photo, ControlSlot.ShutterRightTop, null)
        assertNull(emptied.element(photo, ControlSlot.ShutterRightTop))
        val moved = emptied.assign(photo, ControlSlot.ShutterRightTop, CaptureElement.Focus)
        assertEquals(CaptureElement.Focus, moved.element(photo, ControlSlot.ShutterRightTop))
        assertNull(moved.element(photo, ControlSlot.CameraRowEnd))
    }

    @Test fun elementsOutsideTheirModeAreRefused() {
        val a = ControlArrangement.Default
        assertSame(a, a.assign(photo, ControlSlot.ShutterLeftTop, CaptureElement.VideoFps))
        assertSame(a, a.assign(video, ControlSlot.ShutterLeftTop, CaptureElement.Multiframe))
    }

    @Test fun pagesMoveBetweenDrawersAndCanBeHidden() {
        val a = ControlArrangement.Default.movePage(DrawerPage.Tools, DrawerEdge.Bottom)
        assertEquals(listOf(DrawerPage.Exposure, DrawerPage.Image), a.topDrawer)
        assertEquals(listOf(DrawerPage.Look, DrawerPage.Tools), a.bottomDrawer)
        assertEquals(DrawerEdge.Bottom, a.drawerOf(DrawerPage.Tools))
        val hidden = a.movePage(DrawerPage.Look, null)
        assertEquals(listOf(DrawerPage.Tools), hidden.bottomDrawer)
        assertNull(hidden.drawerOf(DrawerPage.Look))
    }

    @Test fun encodeDecodeRoundTripsIncludingEmptySlotsAndDrawers() {
        val a = ControlArrangement.Default
            .assign(photo, ControlSlot.ShutterLeftBottom, null)
            .assign(video, ControlSlot.CameraRowEnd, CaptureElement.Grid)
            .movePage(DrawerPage.Look, null)
        assertEquals(a, ControlArrangement.decode(a.encode()))
        assertEquals(emptyList(), ControlArrangement.decode(a.encode()).bottomDrawer)
    }

    @Test fun decodeDropsUnknownAndMisplacedEntries() {
        val json = """{"photo":{"shutter_left_top":"video_fps","shutter_left_bottom":"nope","camera_row_end":"grid",
            "camera_row_start":"grid","bogus_slot":"focus"},"top":["tools","tools","x"],"bottom":["tools","look"]}"""
        val a = ControlArrangement.decode(json)
        assertEquals(1, a.photo.values.count { it == CaptureElement.Grid })
        assertNull(a.element(photo, ControlSlot.ShutterLeftTop))
        assertEquals(ControlArrangement.DefaultVideo, a.video)
        assertEquals(listOf(DrawerPage.Tools), a.topDrawer)
        assertEquals(listOf(DrawerPage.Look), a.bottomDrawer)
        assertEquals(ControlArrangement.Default, ControlArrangement.decode("not json"))
        assertEquals(ControlArrangement.Default, ControlArrangement.decode(null))
    }

    @Test fun screenOptionsRoundTripAndOldSavesGetTheDefaults() {
        val a = ControlArrangement.Default.copy(glow = GlowColor.Sky, groupLenses = false, viewfinderControls = true, sliders = false, minimal = true)
        assertEquals(a, ControlArrangement.decode(a.encode()))
        val old = ControlArrangement.decode("""{"version":1,"top":["tools"],"bottom":["look"]}""")
        assertEquals(GlowColor.Ember, old.glow)
        assertEquals(true, old.groupLenses)
        assertEquals(false, old.viewfinderControls)
        assertEquals(true, old.sliders)
        assertEquals(false, old.minimal)
        assertEquals(GlowColor.Ember, ControlArrangement.decode("""{"glow":"plaid"}""").glow)
    }

    @Test fun separatedLensesGiveEveryVariantItsOwnGroupInOrder() {
        val lenses = listOf("L35", "D35", "F85").map { LensCapability(it, it, cameraId = if (it.endsWith("35")) "3" else "5") }
        val separated = physicalLensGroups(lenses).separated()
        assertEquals(listOf(listOf("L35"), listOf("D35"), listOf("F85")), separated.map { g -> g.lenses.map { it.id } })
    }
}
