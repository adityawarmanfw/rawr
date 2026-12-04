package com.rawr.camera.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.dp
import com.rawr.camera.architecture.SetCaptureLayout
import com.rawr.camera.architecture.CaptureQuickEvent
import com.rawr.camera.architecture.ToggleScope
import com.rawr.camera.fixtures.CaptureFixtures
import com.rawr.camera.fixtures.InMemoryCaptureScreenController
import com.rawr.camera.model.CaptureControlLayout
import com.rawr.camera.model.ExposureMode
import com.rawr.camera.model.FocusMode
import com.rawr.camera.model.LensCapability
import com.rawr.camera.model.ScopeType
import com.rawr.camera.model.WhiteBalanceMode
import com.rawr.camera.model.ViewfinderQuickState
import com.rawr.camera.model.physicalLensGroups
import com.rawr.camera.registerComposeTestActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class PrototypeCaptureLayoutTest {
    init { registerComposeTestActivity() }

    @get:Rule val compose = createComposeRule()
    private val lenses = listOf("L14", "D14", "L35", "D35", "L85", "D85", "Z170", "Z340", "H14", "H35", "H85", "F35", "F85")
    private val controller = InMemoryCaptureScreenController(
        CaptureFixtures.baseline().copy(
            lenses = lenses.map { name ->
                val cameraId = when {
                    name.endsWith("14") -> "4"
                    name.endsWith("35") -> "3"
                    else -> "5"
                }
                LensCapability(name, name, cameraId = cameraId)
            },
            cameraProfileId = "vivo_x300_ultra"
        ),
        initialSelectedLensId = "L35"
    )
    private var preferredVariants by mutableStateOf(emptyMap<String, String>())
    private var videoControls by mutableStateOf(VideoControlState())

    @After fun tearDown() = controller.close()

    private fun showPrototype() {
        controller.dispatch(SetCaptureLayout(CaptureControlLayout.Prototype))
        compose.setContent {
            val state by controller.state.collectAsState()
            CaptureTheme {
                CaptureScreen(
                    state, controller::dispatch,
                    videoControls = videoControls,
                    quick = ViewfinderQuickState(prototypeLensVariants = preferredVariants),
                    onQuickEvent = { event ->
                        if (event is CaptureQuickEvent.PreferLensVariant) {
                            val group = physicalLensGroups(state.capabilities.lenses)
                                .first { group -> group.lenses.any { it.id == event.lensId } }
                            preferredVariants = preferredVariants + (group.preferenceKey(state.capabilities.cameraProfileId) to event.lensId)
                        }
                    }
                )
            }
        }
    }

    @Test fun exposureCyclesOnReleaseAndQuickControlsRestoresAuto() {
        showPrototype()
        val exposure = compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_EXPOSURE)
        for (mode in listOf(ExposureMode.ShutterPriority, ExposureMode.IsoPriority, ExposureMode.Manual, ExposureMode.Auto)) {
            exposure.performTouchInput { click() }
            compose.runOnIdle { assertEquals(mode, controller.state.value.exposureControl.mode) }
        }
        exposure.performTouchInput { longClick() }
        assertEquals(ExposureMode.Manual, controller.state.value.exposureControl.mode)
        val focus = compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_FOCUS)
        focus.performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag(CaptureTestTags.FOCUS_SCRUB).assertIsDisplayed()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_QUICK).performClick()
        compose.mainClock.advanceTimeBy(250)
        val auto = compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("auto_exposure"))
        auto.performScrollTo().assertIsDisplayed().performTouchInput { click() }
        compose.runOnIdle { assertEquals(ExposureMode.Auto, controller.state.value.exposureControl.mode) }
        compose.mainClock.advanceTimeBy(250)
        compose.onNodeWithTag(CaptureTestTags.EXPOSURE_SCRUB_EV).assertIsDisplayed()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_DRAWER).assertDoesNotExist()
        assertEquals(FocusMode.Mf, controller.state.value.focus.mode)
    }

    @Test fun focusAndWhiteBalanceKeepTheirLongPressAndDoubleTapGestures() {
        showPrototype()
        val focus = compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_FOCUS)
        focus.performTouchInput { longClick() }
        assertEquals(FocusMode.AfLock, controller.state.value.focus.mode)
        focus.performTouchInput { doubleClick() }
        assertEquals(FocusMode.Af, controller.state.value.focus.mode)
        focus.performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals(FocusMode.Mf, controller.state.value.focus.mode) }
        compose.onNodeWithTag(CaptureTestTags.FOCUS_SCRUB).assertIsDisplayed()
        assertExposureShortcutAlignedWithGallery()
        focus.performTouchInput { longClick() }
        assertEquals(FocusMode.Mf, controller.state.value.focus.mode)

        val wb = compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_WB)
        wb.performTouchInput { longClick() }
        assertEquals(WhiteBalanceMode.ManualTempTint, controller.state.value.whiteBalanceMode)
        compose.onNodeWithTag(CaptureTestTags.toneScrub("wb_TEMP")).assertIsDisplayed()
        assertExposureShortcutAlignedWithGallery()
        wb.performTouchInput { doubleClick() }
        assertEquals(WhiteBalanceMode.Auto, controller.state.value.whiteBalanceMode)
        compose.onNodeWithTag(CaptureTestTags.WB_PANEL).assertDoesNotExist()
    }

    private fun assertExposureShortcutAlignedWithGallery() {
        val gallery = compose.onNodeWithTag(CaptureTestTags.THUMBNAIL).fetchSemanticsNode().boundsInRoot
        val shortcut = compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("exposure_rulers"))
            .fetchSemanticsNode().boundsInRoot
        assertEquals(gallery.left, shortcut.left)
        assertEquals(gallery.size, shortcut.size)
    }

    @Test fun lensPickerShowsOnlyVariantsOfTheActivePhysicalCameraAndRemembersTheChoice() {
        showPrototype()
        compose.onNodeWithTag(CaptureTestTags.lens("L35")).performClick()
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("lens_option_D35")).assertIsDisplayed()
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("lens_option_L85")).assertDoesNotExist()
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("lens_option_H35")).performClick()
        assertEquals("H35", controller.state.value.selectedLensId)
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_LENS_PICKER).assertDoesNotExist()

        compose.onNodeWithTag(CaptureTestTags.lens("Z340")).assertDoesNotExist()
        val tele = compose.onNodeWithTag(CaptureTestTags.lens("L85"))
        tele.performClick()
        tele.performClick()
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("lens_option_H35")).assertDoesNotExist()
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("lens_option_Z170")).assertIsDisplayed()
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("lens_option_Z340")).performClick()
        assertEquals("Z340", controller.state.value.selectedLensId)
        compose.onNodeWithTag(CaptureTestTags.lens("L35")).assertDoesNotExist()
        compose.onNodeWithTag(CaptureTestTags.lens("H35")).performClick()
        assertEquals("H35", controller.state.value.selectedLensId)
        compose.onNodeWithTag(CaptureTestTags.lens("Z340")).performClick()
        assertEquals("Z340", controller.state.value.selectedLensId)
    }

    @Test fun compactWhiteBalanceAndExposureScrubsSelectTheMatchingRulers() {
        showPrototype()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_VIEWFINDER_CONTROLS).performClick()
        val wb = compose.onNodeWithTag(CaptureTestTags.COMPACT_WB)
        wb.performTouchInput { swipeRight() }
        compose.onNodeWithTag(CaptureTestTags.toneScrub("wb_TEMP")).assertIsDisplayed()

        compose.onNodeWithTag(CaptureTestTags.COMPACT_SS).performTouchInput { swipeUp() }
        compose.onNodeWithTag(CaptureTestTags.EXPOSURE_SCRUB_SHUTTER).assertIsDisplayed()
        compose.onNodeWithTag(CaptureTestTags.toneScrub("wb_TEMP")).assertDoesNotExist()
        assertEquals(WhiteBalanceMode.ManualTempTint, controller.state.value.whiteBalanceMode)

        wb.performTouchInput { swipeRight() }
        compose.onNodeWithTag(CaptureTestTags.toneScrub("wb_TINT")).assertIsDisplayed()
        compose.onNodeWithTag(CaptureTestTags.COMPACT_ISO).performTouchInput { swipeUp() }
        compose.onNodeWithTag(CaptureTestTags.EXPOSURE_SCRUB_ISO).assertIsDisplayed()
        compose.onNodeWithTag(CaptureTestTags.toneScrub("wb_TINT")).assertDoesNotExist()
    }

    @Test fun viewfinderDragWorksAndVideoKeepsTheTrayStationary() {
        showPrototype()
        val rail = compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_LENS_RAIL)
        val before = rail.fetchSemanticsNode().boundsInRoot
        val viewfinder = compose.onNodeWithTag(CaptureTestTags.VIEWFINDER)
        val photo = viewfinder.fetchSemanticsNode().boundsInRoot
        assertEquals(.75f, photo.width / photo.height, .002f)
        val shutter = compose.onNodeWithTag(CaptureTestTags.SHUTTER).fetchSemanticsNode().boundsInRoot
        val exposureMonitor = compose.onNodeWithTag(CaptureTestTags.EXPOSURE_MONITOR)
        val videoTiming = compose.onNodeWithTag(CaptureTestTags.VIDEO_TIMING_MONITOR)
        val monitorBounds = exposureMonitor.fetchSemanticsNode().boundsInRoot
        assertTrue(monitorBounds.top > shutter.bottom)
        videoTiming.assertDoesNotExist()
        val multiframeCenter = compose.onNodeWithTag(CaptureTestTags.COMPACT_MULTIFRAME).fetchSemanticsNode().boundsInRoot.center
        val filmCenter = compose.onNodeWithTag(CaptureTestTags.COMPACT_FILMSIM).fetchSemanticsNode().boundsInRoot.center
        val resolution = compose.onNodeWithTag(CaptureTestTags.VIDEO_RESOLUTION)
        val fps = compose.onNodeWithTag(CaptureTestTags.VIDEO_FPS)
        resolution.assertDoesNotExist()
        fps.assertDoesNotExist()

        viewfinder.performTouchInput { swipeDown() }
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_DRAWER).assertIsDisplayed()
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("close_drawer")).performClick()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_DRAWER).assertDoesNotExist()

        compose.onNodeWithTag(CaptureTestTags.captureMode("Video")).performClick()
        val record = compose.onNodeWithTag(CaptureTestTags.VIDEO_RECORD)
        assertEquals(shutter.center, record.fetchSemanticsNode().boundsInRoot.center)
        assertEquals(before, rail.fetchSemanticsNode().boundsInRoot)
        val standardVideo = viewfinder.fetchSemanticsNode().boundsInRoot
        assertEquals(photo.width, standardVideo.width)
        assertEquals(9f / 16f, standardVideo.width / standardVideo.height, .002f)
        compose.onNodeWithTag(CaptureTestTags.TOPBAR_VIDEO_RESOLUTION).assertDoesNotExist()
        compose.onNodeWithTag(CaptureTestTags.TOPBAR_VIDEO_FPS).assertDoesNotExist()
        assertEquals(multiframeCenter, resolution.fetchSemanticsNode().boundsInRoot.center)
        assertEquals(filmCenter, fps.fetchSemanticsNode().boundsInRoot.center)
        fps.performClick()
        assertEquals(24, controller.state.value.videoFps)
        repeat(2) { resolution.performClick() }
        assertEquals(photo, viewfinder.fetchSemanticsNode().boundsInRoot)
        assertEquals(before, rail.fetchSemanticsNode().boundsInRoot)
        assertEquals(monitorBounds, exposureMonitor.fetchSemanticsNode().boundsInRoot)
        videoTiming.assertDoesNotExist()

        compose.runOnIdle { videoControls = VideoControlState(busy = true) }
        exposureMonitor.assertIsDisplayed()
        videoTiming.assertDoesNotExist()

        compose.runOnIdle { videoControls = VideoControlState(recording = true) }
        resolution.assertIsNotEnabled()
        fps.assertIsNotEnabled()
        exposureMonitor.assertDoesNotExist()
        assertEquals(monitorBounds, videoTiming.fetchSemanticsNode().boundsInRoot)
        assertEquals(shutter.center, record.fetchSemanticsNode().boundsInRoot.center)
        assertEquals(before, rail.fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithTag(CaptureTestTags.VIDEO_AUDIO_METER).assertDoesNotExist()
        compose.onNodeWithTag(CaptureTestTags.VIDEO_RECORD_TIMER).assertIsDisplayed()

        compose.runOnIdle { videoControls = VideoControlState() }
        assertEquals(monitorBounds, exposureMonitor.fetchSemanticsNode().boundsInRoot)
        videoTiming.assertDoesNotExist()
    }

    @Test fun viewfinderControlsAreIndependentOfScopesAndOtherLayoutsKeepTheirTopExposureMonitor() {
        showPrototype()
        compose.runOnIdle { controller.dispatch(ToggleScope(ScopeType.Waveform)) }
        val waveform = compose.onNodeWithTag(CaptureTestTags.scopeCard(ScopeType.Waveform.name))
        val controls = compose.onNodeWithTag(CaptureTestTags.COMPACT_PARAM_ROW)
        val toggle = compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_VIEWFINDER_CONTROLS)
        waveform.assertIsDisplayed()
        controls.assertDoesNotExist()
        toggle.performClick()
        controls.assertIsDisplayed()
        toggle.performClick()
        controls.assertDoesNotExist()
        waveform.assertIsDisplayed()

        val monitor = compose.onNodeWithTag(CaptureTestTags.EXPOSURE_MONITOR)
        for (layout in listOf(CaptureControlLayout.Classic, CaptureControlLayout.Compact)) {
            compose.runOnIdle { controller.dispatch(SetCaptureLayout(layout)) }
            val viewfinder = compose.onNodeWithTag(CaptureTestTags.VIEWFINDER)
            assertTrue(monitor.fetchSemanticsNode().boundsInRoot.bottom <= viewfinder.fetchSemanticsNode().boundsInRoot.top)
            toggle.assertDoesNotExist()
        }
    }

    @Test fun compactKeepsItsOriginalShutterRowAcrossPhotoAndVideo() {
        showPrototype()
        val shutter = compose.onNodeWithTag(CaptureTestTags.SHUTTER)
        shutter.assertWidthIsEqualTo(80.dp)

        compose.runOnIdle { controller.dispatch(SetCaptureLayout(CaptureControlLayout.Compact)) }
        shutter.assertWidthIsEqualTo(70.dp).assertHeightIsEqualTo(70.dp)
        val center = shutter.fetchSemanticsNode().boundsInRoot.center
        val gallery = compose.onNodeWithTag(CaptureTestTags.THUMBNAIL)
        gallery.assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
        val galleryCenter = gallery.fetchSemanticsNode().boundsInRoot.center
        val multiframe = compose.onNodeWithTag(CaptureTestTags.COMPACT_MULTIFRAME).fetchSemanticsNode().boundsInRoot.center
        val film = compose.onNodeWithTag(CaptureTestTags.COMPACT_FILMSIM).fetchSemanticsNode().boundsInRoot.center
        val video = compose.onNodeWithTag(CaptureTestTags.captureMode("Video"))
        assertTrue(galleryCenter.x < center.x && center.x < multiframe.x && multiframe.x < film.x)
        assertEquals(center.y, galleryCenter.y, 1f)
        assertEquals(center.y, multiframe.y, 1f)
        assertEquals(center.y, film.y, 1f)
        assertTrue(video.fetchSemanticsNode().boundsInRoot.top >= shutter.fetchSemanticsNode().boundsInRoot.bottom)
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_LENS_RAIL).assertDoesNotExist()
        compose.onNodeWithTag(CaptureTestTags.lens("D35")).assertExists()

        video.performClick()
        val record = compose.onNodeWithTag(CaptureTestTags.VIDEO_RECORD)
        record.assertWidthIsEqualTo(70.dp).assertHeightIsEqualTo(70.dp)
        assertEquals(center, record.fetchSemanticsNode().boundsInRoot.center)
        gallery.assertDoesNotExist()
        compose.onNodeWithTag(CaptureTestTags.TOPBAR_VIDEO_RESOLUTION).assertIsDisplayed()
        compose.onNodeWithTag(CaptureTestTags.TOPBAR_VIDEO_FPS).assertIsDisplayed()
        compose.onNodeWithTag(CaptureTestTags.VIDEO_TIMING_MONITOR).assertIsDisplayed()
    }
}
