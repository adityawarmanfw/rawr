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
import com.rawr.camera.model.HighlightQuickMode
import com.rawr.camera.model.LensCapability
import com.rawr.camera.model.ScopeType
import com.rawr.camera.model.WhiteBalanceMode
import com.rawr.camera.model.ViewfinderQuickState
import com.rawr.camera.settings.model.AutoKeyExposure
import com.rawr.camera.settings.model.CaptureSharpeningLevel
import com.rawr.camera.settings.model.AntiFlicker
import com.rawr.camera.settings.model.HighlightProtection
import com.rawr.camera.settings.model.RawrAeSettings
import com.rawr.camera.settings.model.RawrBalance
import com.rawr.camera.settings.model.RawrShutterLimit
import com.rawr.camera.settings.model.RawrMetering
import com.rawr.camera.model.physicalLensGroups
import com.rawr.camera.model.requestedCandidateIndexFor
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
    private val compareLog = mutableListOf<Boolean>()
    private var quickState by mutableStateOf(ViewfinderQuickState(rawrAe = RawrAeSettings()))

    @After fun tearDown() = controller.close()

    private fun showPrototype() {
        controller.dispatch(SetCaptureLayout(CaptureControlLayout.Prototype))
        compose.setContent {
            val state by controller.state.collectAsState()
            CaptureTheme {
                CaptureScreen(
                    state, controller::dispatch,
                    videoControls = videoControls,
                    quick = quickState.copy(prototypeLensVariants = preferredVariants),
                    onQuickEvent = { event ->
                        when (event) {
                            CaptureQuickEvent.ToggleRawrAe -> quickState = quickState.copy(rawrAe = quickState.rawrAe.copy(enabled = !quickState.rawrAeEnabled))
                            is CaptureQuickEvent.SetHighlightMode ->
                                quickState = quickState.copy(highlight = quickState.highlight.copy(mode = event.mode))
                            is CaptureQuickEvent.SetMetering -> quickState = quickState.copy(rawrAe = quickState.rawrAe.copy(metering = event.metering))
                            is CaptureQuickEvent.SetRawrAe -> quickState = quickState.copy(rawrAe = event.value)
                            is CaptureQuickEvent.SetAntiFlicker -> quickState = quickState.copy(antiFlicker = event.value)
                            is CaptureQuickEvent.SetAutoMinFps ->
                                quickState = quickState.copy(deviceAe = quickState.deviceAe.copy(autoMinFpsId = event.id))
                            is CaptureQuickEvent.SetMaxPostGain ->
                                quickState = quickState.copy(deviceAe = quickState.deviceAe.copy(maxPostGainId = event.id))
                            is CaptureQuickEvent.SetHighlightProtection ->
                                quickState = quickState.copy(deviceAe = quickState.deviceAe.copy(highlightProtection = event.value))
                            is CaptureQuickEvent.SetAePriorityDisabled ->
                                quickState = quickState.copy(deviceAe = quickState.deviceAe.copy(aePriorityDisabled = event.disabled))
                            is CaptureQuickEvent.CompareLook -> compareLog += event.active
                            is CaptureQuickEvent.SetDynamicRange -> quickState = quickState.copy(dynamicRange = event.level)
                            is CaptureQuickEvent.SetCaptureSharpening -> quickState = quickState.copy(captureSharpening = event.level)
                            is CaptureQuickEvent.SetHighlightCompression ->
                                quickState = quickState.copy(highlight = quickState.highlight.copy(compression = event.value))
                            is CaptureQuickEvent.SetHighlightThreshold ->
                                quickState = quickState.copy(highlight = quickState.highlight.copy(threshold = event.value))
                            else -> Unit
                        }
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
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("mode_auto")).performClick()
        compose.runOnIdle { assertEquals(ExposureMode.Auto, controller.state.value.exposureControl.mode) }
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("close_drawer")).performClick()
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

    private fun openPage(name: String) {
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("page_$name")).performClick()
        compose.waitForIdle()
    }

    @Test fun aeSelectorsLiveInQuickControlsAndTheStripHasNoRail() {
        showPrototype()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_VIEWFINDER_CONTROLS).performClick()
        compose.onNodeWithTag(CaptureTestTags.RAIL_AE).assertDoesNotExist()
        compose.onNodeWithTag(CaptureTestTags.RAIL_METERING).assertDoesNotExist()
        compose.onNodeWithTag(CaptureTestTags.RAIL_HIGHLIGHT).assertDoesNotExist()
        // The look is edited in the swipe-up drawer, not in a strip over the viewfinder.
        compose.onNodeWithTag(CaptureTestTags.TONEMAP_STRIP).assertDoesNotExist()
        compose.onNodeWithTag(CaptureTestTags.COMPACT_PARAM_ROW).assertIsDisplayed()

        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_QUICK).performClick()
        fun item(id: String) = compose.onNodeWithTag(CaptureTestTags.prototypePanelItem(id))
        // Exposure page: each auto exposure shows its own settings.
        item("metering_avg").assertIsEnabled().performClick()
        assertEquals(RawrMetering.Average, quickState.metering)
        // The slowest shutter is a scrub cell: assert it starts at Auto and can be scrolled into view and reset.
        item("slowest_shutter").performScrollTo().assertIsDisplayed()
        assertEquals(RawrShutterLimit.AUTO_NS, quickState.rawrAe.maxShutterNs)
        item("balance_faster").performScrollTo().performClick()
        assertEquals(RawrBalance.Faster, quickState.rawrAe.balance)
        item("digital_gain_max").performScrollTo().performClick()
        assertEquals(com.rawr.camera.settings.model.RawrDigitalGain.Maximum, quickState.rawrAe.digitalGain)
        item("min_fps_15").assertDoesNotExist()
        item("ae_mode_device").performScrollTo().performClick()
        assertEquals(false, quickState.rawrAeEnabled)
        item("metering_avg").assertDoesNotExist()
        item("min_fps_15").performScrollTo().performClick()
        assertEquals("fps.15", quickState.deviceAe.autoMinFpsId)
        item("above_limit_soft").performScrollTo().performClick()
        assertEquals(HighlightProtection.Low, quickState.deviceAe.highlightProtection)
        item("boost_limit_1x").performScrollTo().performClick()
        item("above_limit_soft").performScrollTo().assertIsNotEnabled()
        item("shutter_iso_lock_manual").performScrollTo().performClick()
        assertEquals(true, quickState.deviceAe.aePriorityDisabled)
        item("anti_flicker_50_hz").performScrollTo().performClick()
        assertEquals(AntiFlicker.Hz50, quickState.antiFlicker)
        item("ae_mode_rawr").performScrollTo().performClick()
        assertEquals(true, quickState.rawrAeEnabled)
        item("anti_flicker_50_hz").performScrollTo().assertIsEnabled()

        // Image page: the highlight sliders only apply to Opposed. Every row is always there, only dimmed.
        openPage("image")
        item("highlight_threshold").assertIsNotEnabled()
        item("highlights_opposed").performClick()
        assertEquals(HighlightQuickMode.Opposed, quickState.highlight.mode)
        item("highlight_threshold").assertIsEnabled()
        item("highlight_compression").assertIsEnabled()
        item("highlights_off").performClick()
        assertEquals(HighlightQuickMode.Off, quickState.highlight.mode)
        item("highlight_threshold").assertIsNotEnabled()
    }

    @Test fun tappingBesideTheEvValueStepsItAndTheValueItselfDoesNot() {
        showPrototype()
        fun index() = controller.state.value.requestedCandidateIndexFor(com.rawr.camera.model.ExposureParameter.Ev)
        val rail = compose.onNodeWithTag(CaptureTestTags.EXPOSURE_SCRUB_EV)
        fun tap(fraction: Float) {
            rail.performTouchInput { click(androidx.compose.ui.geometry.Offset(width * fraction, centerY)) }
            compose.mainClock.advanceTimeBy(600)   // past the double-tap window
            compose.waitForIdle()
        }
        val start = index()
        tap(.85f)
        assertEquals(start + 1, index())
        tap(.15f)
        assertEquals(start, index())
        tap(.5f)
        assertEquals(start, index())
        tap(.15f)
        assertEquals(start - 1, index())
    }

    @Test fun waveformAndItsStyleAreOneSegmentedControl() {
        showPrototype()
        controller.dispatch(com.rawr.camera.architecture.ToggleMonitorPanel)
        compose.waitForIdle()
        fun item(id: String) = compose.onNodeWithTag(CaptureTestTags.prototypePanelItem(id))
        fun scopes() = controller.state.value.activeScopes
        item("waveform_rgb").performClick()
        assertTrue(ScopeType.Waveform in scopes())
        assertEquals(com.rawr.camera.model.WaveformMode.RgbOverlay, controller.state.value.waveformMode)
        item("waveform_luma").performClick()
        assertTrue(ScopeType.Waveform in scopes())
        assertEquals(com.rawr.camera.model.WaveformMode.Luma, controller.state.value.waveformMode)
        item("waveform_off").performClick()
        assertTrue(ScopeType.Waveform !in scopes())
        item("vectorscope_on").performClick()
        assertTrue(ScopeType.Vectorscope in scopes())
    }

    @Test fun swipingUpOnTheViewfinderOpensTheLookDrawerAtTheHeightOfTheTray() {
        showPrototype()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_LOOK).assertDoesNotExist()
        compose.onNodeWithTag(CaptureTestTags.VIEWFINDER).performTouchInput { swipeUp() }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        val look = compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_LOOK)
        look.assertIsDisplayed()
        assertEquals(PrototypeControlsHeight.value, look.fetchSemanticsNode().boundsInRoot.height / compose.density.density, 1f)
        // Sections for the plain profile are Light / Colour / Output; the quick-controls scrim is not used.
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("look_section_light")).assertIsDisplayed()
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("look_section_colour")).assertIsDisplayed()
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("panel_scrim")).assertDoesNotExist()
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("close_look")).performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_LOOK).assertDoesNotExist()
    }

    @Test fun aToneCardEditsTheRenderToneAndResets() {
        showPrototype()
        compose.onNodeWithTag(CaptureTestTags.VIEWFINDER).performTouchInput { swipeUp() }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        fun item(id: String) = compose.onNodeWithTag(CaptureTestTags.prototypePanelItem(id))
        item("look_reset_all").assertDoesNotExist()
        item("look_section_colour").performClick()
        compose.waitForIdle()
        item("look_param_contrast").performSemanticsAction(SemanticsActions.SetProgress) { it(30f) }
        compose.waitForIdle()
        assertEquals(30, controller.state.value.contrast)
        item("look_param_contrast").performTouchInput { doubleClick() }
        compose.waitForIdle()
        assertEquals(0, controller.state.value.contrast)
        item("look_param_saturation").performSemanticsAction(SemanticsActions.SetProgress) { it(15f) }
        item("look_param_vibrance").performSemanticsAction(SemanticsActions.SetProgress) { it(-10f) }
        compose.waitForIdle()
        item("look_reset_all").performClick()
        compose.waitForIdle()
        assertEquals(0, controller.state.value.saturation)
        assertEquals(0, controller.state.value.vibrance)
    }

    @Test fun draggingACellScrubsItRelatively() {
        showPrototype()
        compose.onNodeWithTag(CaptureTestTags.VIEWFINDER).performTouchInput { swipeUp() }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        fun item(id: String) = compose.onNodeWithTag(CaptureTestTags.prototypePanelItem(id))
        item("look_section_colour").performClick()
        compose.waitForIdle()
        val start = controller.state.value.contrast
        item("look_param_contrast").performTouchInput { swipeRight() }
        compose.waitForIdle()
        assertTrue(controller.state.value.contrast > start)
        for (i in 1..2) {
            item("look_param_contrast").performTouchInput { swipeLeft() }
            compose.waitForIdle()
            }
        assertTrue(controller.state.value.contrast < start)
    }

    @Test fun holdingBeforeComparesAndReleasingRestores() {
        showPrototype()
        compose.onNodeWithTag(CaptureTestTags.VIEWFINDER).performTouchInput { swipeUp() }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        fun item(id: String) = compose.onNodeWithTag(CaptureTestTags.prototypePanelItem(id))
        item("look_compare").assertDoesNotExist()                 // nothing to compare yet
        item("look_section_colour").performClick()
        compose.waitForIdle()
        item("look_param_contrast").performSemanticsAction(SemanticsActions.SetProgress) { it(25f) }
        compose.waitForIdle()
        item("look_compare").assertIsDisplayed()
        item("look_compare_badge").assertDoesNotExist()
        item("look_compare").performTouchInput { down(center) }
        compose.waitForIdle()
        assertEquals(listOf(true), compareLog.toList())
        item("look_compare_badge").assertIsDisplayed()          // the preview says it is showing the original
        item("look_compare").performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(listOf(true, false), compareLog.toList())
        item("look_compare_badge").assertDoesNotExist()
    }

    @Test fun theCornerArrowsOpenTheLookAndQuickDrawers() {
        showPrototype()
        // Two separate, full-size targets that do not touch the Photo/Video selector.
        val density = compose.density.density
        val up = compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_LOOK_OPEN).fetchSemanticsNode().boundsInRoot
        val down = compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_QUICK).fetchSemanticsNode().boundsInRoot
        val modes = compose.onNodeWithTag(CaptureTestTags.MODE_SELECTOR).fetchSemanticsNode().boundsInRoot
        for (bounds in listOf(up, down)) {
            assertTrue(bounds.width / density >= 43.5f && bounds.height / density >= 47.5f)
        }
        assertTrue(up.left >= modes.right)
        assertTrue(up.right <= down.left + 1f)
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_LOOK_OPEN).performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_LOOK).assertIsDisplayed()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_DRAWER).assertDoesNotExist()
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("close_look")).performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_QUICK).performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_DRAWER).assertIsDisplayed()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_LOOK).assertDoesNotExist()
    }

    @Test fun theLookTitleOpensTheLookChooser() {
        showPrototype()
        compose.onNodeWithTag(CaptureTestTags.VIEWFINDER).performTouchInput { swipeUp() }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("look_title")).performClick()
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("look_pick_0")).assertIsDisplayed()
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("look_pick_0")).performClick()
        compose.onNodeWithTag(CaptureTestTags.prototypePanelItem("look_section_light")).assertIsDisplayed()
    }

    @Test fun exposureModeRowPicksAnyModeDirectly() {
        showPrototype()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_QUICK).performClick()
        compose.waitForIdle()
        fun item(id: String) = compose.onNodeWithTag(CaptureTestTags.prototypePanelItem(id))
        item("mode_iso").performClick()
        assertEquals(ExposureMode.IsoPriority, controller.state.value.exposureControl.mode)
        item("mode_manual").performClick()
        assertEquals(ExposureMode.Manual, controller.state.value.exposureControl.mode)
        item("mode_auto").performClick()
        assertEquals(ExposureMode.Auto, controller.state.value.exposureControl.mode)
        openPage("tools")
        item("auto_exposure").assertDoesNotExist()
        item("wb_presets").assertDoesNotExist()
    }

    @Test fun dynamicRangeAndCaptureSharpeningAreQuickControls() {
        showPrototype()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_QUICK).performClick()
        openPage("image")
        fun item(id: String) = compose.onNodeWithTag(CaptureTestTags.prototypePanelItem(id))
        item("dynamic_range_strong").performClick()
        assertEquals(AutoKeyExposure.Strong, quickState.dynamicRange)
        item("dynamic_range_off").performClick()
        assertEquals(AutoKeyExposure.Off, quickState.dynamicRange)

        item("sharpening_sharp").performScrollTo().performClick()
        assertEquals(CaptureSharpeningLevel.Sharp, quickState.captureSharpening)
        item("sharpening_max").performScrollTo().performClick()
        assertEquals(CaptureSharpeningLevel.Sharpest, quickState.captureSharpening)
        item("sharpening_off").performScrollTo().performClick()
        assertEquals(null, quickState.captureSharpening)
    }

    @Test fun quickControlsHaveThreePagesAndTheDrawerKeepsOneHeight() {
        showPrototype()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_QUICK).performClick()
        compose.waitForIdle()
        fun drawerHeight() = compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_DRAWER).fetchSemanticsNode().boundsInRoot.height
        fun item(id: String) = compose.onNodeWithTag(CaptureTestTags.prototypePanelItem(id))
        val height = drawerHeight()
        item("ae_mode_rawr").assertIsDisplayed()
        item("page_dots").assertIsDisplayed()

        openPage("image")
        item("highlights_prop").assertIsDisplayed()
        item("sharpening_off").performScrollTo().assertIsDisplayed()
        assertEquals(height, drawerHeight(), .5f)

        openPage("tools")
        item("grid").assertIsDisplayed()
        item("renderer").assertIsDisplayed()
        assertEquals(height, drawerHeight(), .5f)

        openPage("exposure")
        item("metering_matrix").assertIsDisplayed()
        assertEquals(height, drawerHeight(), .5f)
    }

    @Test fun theHighlightCellsScrubAndDoubleTapResets() {
        showPrototype()
        compose.onNodeWithTag(CaptureTestTags.PROTOTYPE_QUICK).performClick()
        fun item(id: String) = compose.onNodeWithTag(CaptureTestTags.prototypePanelItem(id))
        openPage("image")
        item("highlight_threshold").assertIsNotEnabled()          // only Opposed uses them
        item("highlights_opposed").performClick()
        item("highlight_threshold").assertIsEnabled()

        item("highlight_threshold").performSemanticsAction(SemanticsActions.SetProgress) { it(1.5f) }
        assertEquals(1.5f, quickState.highlight.threshold, .001f)
        item("highlight_threshold").performTouchInput { doubleClick() }
        compose.waitForIdle()
        assertEquals(1f, quickState.highlight.threshold, .001f)

        val start = quickState.highlight.compression
        item("highlight_compression").performTouchInput { swipeRight() }
        compose.waitForIdle()
        assertTrue(quickState.highlight.compression > start)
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
