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
        assertEquals(CaptureElement.ExposureMode, a.element(photo, ControlSlot.PlateLeftTop))
        assertEquals(CaptureElement.FilmSim, a.element(photo, ControlSlot.PlateRightBottom))
        assertEquals(CaptureElement.VideoFps, a.element(video, ControlSlot.PlateRightBottom))
        assertEquals(CaptureElement.WhiteBalance, a.element(video, ControlSlot.CameraRowStart))
        assertEquals(listOf(DrawerPage.Exposure, DrawerPage.Image, DrawerPage.Tools), a.topDrawer)
        assertEquals(listOf(DrawerPage.Look), a.bottomDrawer)
    }

    @Test fun placingAnElementThatSitsElsewhereSwapsTheTwoSlots() {
        val a = ControlArrangement.Default.assign(photo, ControlSlot.PlateLeftTop, CaptureElement.FilmSim)
        assertEquals(CaptureElement.FilmSim, a.element(photo, ControlSlot.PlateLeftTop))
        assertEquals(CaptureElement.ExposureMode, a.element(photo, ControlSlot.PlateRightBottom))
        // Video is a separate arrangement.
        assertEquals(ControlArrangement.DefaultVideo, a.video)
    }

    @Test fun placingIntoAnEmptySlotMovesTheElement() {
        val emptied = ControlArrangement.Default.assign(photo, ControlSlot.PlateRightTop, null)
        assertNull(emptied.element(photo, ControlSlot.PlateRightTop))
        val moved = emptied.assign(photo, ControlSlot.PlateRightTop, CaptureElement.Focus)
        assertEquals(CaptureElement.Focus, moved.element(photo, ControlSlot.PlateRightTop))
        assertNull(moved.element(photo, ControlSlot.CameraRowEnd))
    }

    @Test fun elementsOutsideTheirModeAreRefused() {
        val a = ControlArrangement.Default
        assertSame(a, a.assign(photo, ControlSlot.PlateLeftTop, CaptureElement.VideoFps))
        assertSame(a, a.assign(video, ControlSlot.PlateLeftTop, CaptureElement.Multiframe))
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
            .assign(photo, ControlSlot.PlateLeftBottom, null)
            .assign(video, ControlSlot.CameraRowEnd, CaptureElement.Grid)
            .movePage(DrawerPage.Look, null)
        assertEquals(a, ControlArrangement.decode(a.encode()))
        assertEquals(emptyList(), ControlArrangement.decode(a.encode()).bottomDrawer)
    }

    @Test fun decodeDropsUnknownAndMisplacedEntries() {
        val json = """{"photo":{"plate_left_top":"video_fps","plate_left_bottom":"nope","camera_row_end":"grid",
            "camera_row_start":"grid","bogus_slot":"focus"},"top":["tools","tools","x"],"bottom":["tools","look"]}"""
        val a = ControlArrangement.decode(json)
        assertEquals(1, a.photo.values.count { it == CaptureElement.Grid })
        assertNull(a.element(photo, ControlSlot.PlateLeftTop))
        assertEquals(ControlArrangement.DefaultVideo, a.video)
        assertEquals(listOf(DrawerPage.Tools), a.topDrawer)
        assertEquals(listOf(DrawerPage.Look), a.bottomDrawer)
        assertEquals(ControlArrangement.Default, ControlArrangement.decode("not json"))
        assertEquals(ControlArrangement.Default, ControlArrangement.decode(null))
    }
}
