package com.rawr.camera.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rawr.camera.architecture.*
import com.rawr.camera.model.*
import com.rawr.camera.settings.model.AntiFlicker
import com.rawr.camera.settings.model.HighlightProtection
import com.rawr.camera.settings.model.RawrAeSpeed
import com.rawr.camera.settings.model.RawrBalance
import com.rawr.camera.settings.model.RawrDigitalGain
import com.rawr.camera.settings.model.RawrShutterLimit
import com.rawr.camera.settings.model.RawrMetering
import com.rawr.camera.settings.model.RawrNightLook
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal val PrototypePanel = Color(0xFF0D0F10)
internal val PrototypeTile = Color(0xFF1D2022)
internal val PrototypeSelection = Color(0xFF343638)
internal val PrototypeTextColor = Color(0xFFECEDED)
internal val PrototypeMuted = Color(0xFF9A9DA0)
internal val TileShape = RoundedCornerShape(9.dp)

@Composable
internal fun Modifier.prototypeVerticalSwipe(
    down: Boolean,
    onProgress: ((Float?) -> Unit)? = null,
    onSwipe: () -> Unit
): Modifier {
    val onSwipeUpdated by rememberUpdatedState(onSwipe)
    val onProgressUpdated by rememberUpdatedState(onProgress)
    return pointerInput(down) {
        var distance = 0f
        detectVerticalDragGestures(
            onDragStart = { distance = 0f },
            onVerticalDrag = { change, delta ->
                change.consume()
                distance += delta
                if (down) onProgressUpdated?.invoke(distance.coerceAtLeast(0f))
            },
            onDragEnd = {
                val movement = if (down) distance else -distance
                if (movement >= 32.dp.toPx()) onSwipeUpdated()
                onProgressUpdated?.invoke(null)
            },
            onDragCancel = { onProgressUpdated?.invoke(null) }
        )
    }
}

/** Pull down / swipe up on one node. Two vertical detectors on the same node would consume each other's drags. */
@Composable
internal fun Modifier.prototypeVerticalSwipes(
    onProgress: ((Float?) -> Unit)?,
    onDown: (() -> Unit)?,
    onUp: (() -> Unit)?
): Modifier {
    val down by rememberUpdatedState(onDown)
    val up by rememberUpdatedState(onUp)
    val progress by rememberUpdatedState(onProgress)
    return pointerInput(Unit) {
        var distance = 0f
        detectVerticalDragGestures(
            onDragStart = { distance = 0f },
            onVerticalDrag = { change, delta ->
                change.consume()
                distance += delta
                if (down != null) progress?.invoke(distance.coerceAtLeast(0f))
            },
            onDragEnd = {
                val threshold = 32.dp.toPx()
                if (distance >= threshold) down?.invoke() else if (-distance >= threshold) up?.invoke()
                progress?.invoke(null)
            },
            onDragCancel = { progress?.invoke(null) }
        )
    }
}

@Composable
internal fun PrototypeText(
    label: String,
    color: Color = PrototypeTextColor,
    orientation: Orientation = Orientation.Portrait,
    modifier: Modifier = Modifier,
    size: Int = 12,
    maxLines: Int = 1,
    overPreview: Boolean = false,
    emphasized: Boolean = false,
    glow: Color? = null
) {
    PlateGlowBox(glow != null) { tint ->
        Text(
            label.uppercase(), modifier.uprightInLandscape(orientation),
            style = PrototypeLabelStyle.copy(
                fontSize = size.sp,
                fontWeight = if (emphasized) FontWeight.SemiBold else PrototypeLabelStyle.fontWeight,
                textAlign = TextAlign.Center,
                shadow = if (overPreview) ViewfinderTextStyle.shadow else null
            ),
            color = tint ?: if (glow != null) glow else color, maxLines = maxLines, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun PrototypeButton(
    tag: String,
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean? = null,
    role: Role = Role.Button,
    stateLabel: String? = null,
    onClick: () -> Unit,
    onHold: (() -> Unit)? = null,
    holdLabel: String? = null,
    onDoubleTap: (() -> Unit)? = null,
    doubleTapLabel: String? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val haptics = LocalCaptureHaptics.current
    val click = { haptics.selection(); onClick() }
    val interaction = if (role == Role.Switch && active != null && onHold == null) {
        Modifier.clip(TileShape).toggleable(active, enabled = enabled, role = role) { click() }
    } else {
        Modifier.captureCombinedClickable(
            shape = TileShape,
            enabled = enabled,
            role = role,
            onClick = click,
            onLongClick = onHold?.let { { haptics.longPress(); it() } },
            onLongClickLabel = holdLabel,
            onDoubleClick = onDoubleTap?.let { { haptics.selection(); it() } }
        )
    }
    Box(
        modifier.testTag(tag).then(interaction).semantics {
            contentDescription = description
            if (active != null && role != Role.Switch) selected = active
            stateLabel?.let { stateDescription = it }
            if (enabled && onDoubleTap != null && doubleTapLabel != null) {
                customActions = listOf(CustomAccessibilityAction(doubleTapLabel) {
                    haptics.selection()
                    onDoubleTap()
                    true
                })
            }
        },
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
private fun PrototypePanelShell(
    title: String,
    tag: String,
    onClose: () -> Unit,
    modifier: Modifier,
    drawer: Boolean = false,
    titleContent: @Composable () -> Unit = { PrototypeText(title, size = 15, modifier = Modifier.padding(start = 2.dp)) },
    content: @Composable ColumnScope.() -> Unit
) {
    val topRadius = if (drawer) 0.dp else 14.dp
    val shape = RoundedCornerShape(topStart = topRadius, topEnd = topRadius, bottomStart = 14.dp, bottomEnd = 14.dp)
    Column(
        modifier.testTag(tag).background(PrototypePanel, shape)
            .pointerInput(Unit) { detectTapGestures(onTap = {}) }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().then(if (drawer) Modifier.prototypeVerticalSwipe(false, onSwipe = onClose) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            titleContent()
            PrototypeButton(
                tag = CaptureTestTags.prototypePanelItem("close_${tag.substringAfterLast('_')}"),
                description = "Close ${title.lowercase()}",
                modifier = Modifier.size(48.dp),
                onClick = onClose
            ) {
                Icon(Icons.Outlined.Close, null, Modifier.size(19.dp), tint = PrototypeTextColor)
            }
        }
        content()
    }
}

private val QuickPages = listOf("Exposure", "Image", "Tools")

/**
 * Swipeable pages under tabs, grouped like Settings: Exposure (how the frame is exposed), Image (how it is
 * rendered: highlights, dynamic range, sharpening) and Tools (everything else).
 * The pager is as tall as its tallest page, so swiping never resizes the drawer.
 */
@Composable
internal fun PrototypeQuickControls(
    state: CaptureUiState,
    dispatch: CaptureDispatch,
    videoLocked: Boolean,
    quick: ViewfinderQuickState,
    onQuickEvent: (CaptureQuickEvent) -> Unit,
    initialPage: Int,
    onPageChange: (Int) -> Unit,
    onClose: () -> Unit,
    onSelectExposureMode: (ExposureMode) -> Unit,
    onOpenMonitoring: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRenderer: () -> Unit,
    modifier: Modifier
) {
    PrototypePagedDrawer(
        title = "Quick controls", tag = CaptureTestTags.PROTOTYPE_DRAWER, pages = QuickPages,
        initialPage = initialPage, onPageChange = onPageChange, onClose = onClose, modifier = modifier
    ) { page ->
        when (page) {
            0 -> QuickExposurePage(state, quick, onQuickEvent, onSelectExposureMode)
            1 -> QuickImagePage(quick, onQuickEvent, photo = state.captureMode == CaptureMode.Photo)
            else -> QuickToolsPage(state, dispatch, videoLocked, onOpenMonitoring, onOpenSettings, onOpenRenderer)
        }
    }
}

/**
 * Tabs in the header, swipeable pages, and page dots. The pager is as tall as its tallest page, so swiping never
 * resizes the drawer. [fromBottom] flips the corners and the dismiss swipe for a drawer that rises from the bottom.
 */
@Composable
private fun PrototypePagedDrawer(
    title: String,
    tag: String,
    pages: List<String>,
    initialPage: Int,
    onPageChange: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
    pageContent: @Composable ColumnScope.(Int) -> Unit
) {
    val pager = rememberPagerState(initialPage = initialPage.coerceIn(0, pages.lastIndex)) { pages.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect(onPageChange) }
    PrototypePanelShell(
        title, tag, onClose, modifier, drawer = true,
        titleContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                pages.forEachIndexed { index, name ->
                    val active = pager.targetPage == index
                    PrototypeButton(
                        tag = CaptureTestTags.prototypePanelItem("page_${name.lowercase()}"),
                        description = "$name page",
                        active = active,
                        role = Role.Tab,
                        modifier = Modifier.height(48.dp).widthIn(min = 48.dp),
                        onClick = { scope.launch { pager.animateScrollToPage(index) } }
                    ) {
                        PrototypeText(
                            name, if (active) PrototypeTextColor else PrototypeMuted,
                            modifier = Modifier.padding(horizontal = 8.dp), size = 15, emphasized = active
                        )
                    }
                }
            }
        }
    ) {
        var tallest by remember { mutableIntStateOf(0) }
        val density = LocalDensity.current
        HorizontalPager(
            pager,
            Modifier.fillMaxWidth().weight(1f, fill = false)
                .then(if (tallest > 0) Modifier.height(with(density) { tallest.toDp() }) else Modifier),
            beyondViewportPageCount = pages.lastIndex,
            verticalAlignment = Alignment.Top
        ) { page ->
            Column(
                Modifier.fillMaxWidth().onSizeChanged { tallest = maxOf(tallest, it.height) }
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) { pageContent(page) }
        }
        PrototypePageDots(pages.size, pager.targetPage)
    }
}

/** The current page is a short bar, the others are dots; also tells you the drawer slides sideways. */
@Composable
private fun PrototypePageDots(count: Int, current: Int) {
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp).testTag(CaptureTestTags.prototypePanelItem("page_dots"))
            .clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { index ->
            val active = index == current
            val width by animateDpAsState(if (active) 14.dp else 4.dp, label = "pageDot")
            Box(
                Modifier.size(width = width, height = 4.dp)
                    .background(if (active) PrototypeTextColor else PrototypeSelection, RoundedCornerShape(2.dp))
            )
        }
    }
}

@Composable
private fun QuickExposurePage(
    state: CaptureUiState,
    quick: ViewfinderQuickState,
    onQuickEvent: (CaptureQuickEvent) -> Unit,
    onSelectExposureMode: (ExposureMode) -> Unit
) {
    // Every row is always present, only dimmed when it does not apply, so nothing here changes the drawer's height.
    // Direct choice of the exposure mode the tray button only cycles through.
    val modes = listOf(ExposureMode.Auto, ExposureMode.Manual, ExposureMode.ShutterPriority, ExposureMode.IsoPriority)
    PrototypeSegmented(
        "mode", "Mode", listOf("Auto", "Manual", "Shutter", "ISO"), modes.indexOf(state.exposureControl.mode), true,
        optionEnabled = { modes[it] in state.capabilities.supportedExposureModes }
    ) { onSelectExposureMode(modes[it]) }
    PrototypeSegmented(
        "ae_mode", "AE mode", listOf("Rawr", "Device"), if (quick.rawrAeEnabled) 0 else 1, !quick.locked
    ) { if ((it == 0) != quick.rawrAeEnabled) onQuickEvent(CaptureQuickEvent.ToggleRawrAe) }
    // Each auto exposure shows its own settings, the same ones as Settings > Auto Exposure. The pager keeps the
    // height of the tallest state, so switching never resizes the drawer.
    if (quick.rawrAeEnabled) RawrAeRows(quick, onQuickEvent) else DeviceAeRows(quick, onQuickEvent)
    PrototypeSegmented(
        "anti_flicker", "Anti-flicker", AntiFlicker.entries.map { it.label }, quick.antiFlicker.ordinal, !quick.locked
    ) { onQuickEvent(CaptureQuickEvent.SetAntiFlicker(AntiFlicker.entries[it])) }
}

@Composable
private fun RawrAeRows(quick: ViewfinderQuickState, onQuickEvent: (CaptureQuickEvent) -> Unit) {
    val ae = quick.rawrAe
    val enabled = !quick.locked
    fun set(value: com.rawr.camera.settings.model.RawrAeSettings) = onQuickEvent(CaptureQuickEvent.SetRawrAe(value))
    PrototypeSegmented(
        "metering", "Metering", listOf("Matrix", "Centre", "Avg", "High"), ae.metering.ordinal, enabled
    ) { onQuickEvent(CaptureQuickEvent.SetMetering(RawrMetering.entries[it])) }
    PrototypeSegmented(
        "night_look", "Night look", RawrNightLook.entries.map { it.label }, ae.nightLook.ordinal, enabled
    ) { set(ae.copy(nightLook = RawrNightLook.entries[it])) }
    PrototypeScrubCell(
        tag = CaptureTestTags.prototypePanelItem("slowest_shutter"), label = "Slowest shutter",
        displayValue = RawrShutterLimit.label(RawrShutterLimit.positionOf(ae.maxShutterNs)),
        value = RawrShutterLimit.positionOf(ae.maxShutterNs).toFloat(), defaultValue = 0f,
        minimum = 0f, maximum = RawrShutterLimit.MAX_POSITION.toFloat(), step = 1f, enabled = enabled,
        onScrub = { set(ae.copy(maxShutterNs = RawrShutterLimit.nsAt(it.roundToInt()))) },
        onReset = { set(ae.copy(maxShutterNs = RawrShutterLimit.AUTO_NS)) },
        onFinished = {}, modifier = Modifier.fillMaxWidth()
    )
    PrototypeSegmented(
        "balance", "Shutter / ISO balance", RawrBalance.entries.map { it.label }, ae.balance.ordinal, enabled,
        stacked = true
    ) { set(ae.copy(balance = RawrBalance.entries[it])) }
    PrototypeSegmented(
        "digital_gain", "Digital gain",
        RawrDigitalGain.entries.map { it.label.removeSuffix(" EV").replace("Maximum", "Max") },
        ae.digitalGain.ordinal, enabled, stacked = true
    ) { set(ae.copy(digitalGain = RawrDigitalGain.entries[it])) }
    PrototypeSegmented(
        "adaptation", "Adaptation speed", RawrAeSpeed.entries.map { it.label }, ae.speed.ordinal, enabled
    ) { set(ae.copy(speed = RawrAeSpeed.entries[it])) }
}

@Composable
private fun DeviceAeRows(quick: ViewfinderQuickState, onQuickEvent: (CaptureQuickEvent) -> Unit) {
    val device = quick.deviceAe
    val enabled = !quick.locked
    // Optimistic until probed so a supporting camera never flashes disabled.
    val hardware = com.rawr.camera.settings.ui.LocalLensHardware.current
    val prioritySupported by produceState(true, hardware) { value = hardware.aePrioritySupported() }
    val capabilities = remember { com.rawr.camera.settings.model.SettingsCatalog.capabilities() }
    val fps = capabilities.autoMinFpsChoices
    val gains = capabilities.maxPostGainChoices
    PrototypeSegmented(
        "min_fps", "Auto minimum FPS", fps.map { it.label.removeSuffix(" fps") },
        fps.indexOfFirst { it.id == device.autoMinFpsId }, enabled, stacked = true
    ) { onQuickEvent(CaptureQuickEvent.SetAutoMinFps(fps[it].id)) }
    PrototypeSegmented(
        "boost_limit", "Boost limit", gains.map { it.label }, gains.indexOfFirst { it.id == device.maxPostGainId }, enabled
    ) { onQuickEvent(CaptureQuickEvent.SetMaxPostGain(gains[it].id)) }
    PrototypeSegmented(
        "above_limit", "Above the limit", HighlightProtection.entries.map { it.label },
        device.highlightProtection.ordinal, enabled && device.boostLimited
    ) { onQuickEvent(CaptureQuickEvent.SetHighlightProtection(HighlightProtection.entries[it])) }
    PrototypeSegmented(
        "shutter_iso_lock", "Locking shutter / ISO", listOf("Priority", "Manual"),
        if (device.aePriorityDisabled || !prioritySupported) 1 else 0, enabled && prioritySupported
    ) { onQuickEvent(CaptureQuickEvent.SetAePriorityDisabled(it == 1)) }
}

@Composable
private fun QuickImagePage(quick: ViewfinderQuickState, onQuickEvent: (CaptureQuickEvent) -> Unit, photo: Boolean) {
    val highlight = quick.highlight
    val tuning = highlight.mode == HighlightQuickMode.Opposed
    // The tuning sliders sit inside the Highlights card, so it is clear what they belong to.
    Column(Modifier.fillMaxWidth().background(PrototypeTile, TileShape)) {
        PrototypeSegmented(
            "highlights", "Highlights", listOf("Off", "Prop", "Opposed"), highlight.mode.ordinal, !quick.locked,
            contained = true
        ) { onQuickEvent(CaptureQuickEvent.SetHighlightMode(HighlightQuickMode.entries[it])) }
        Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(1.dp).background(PrototypeSelection))
        // Same ranges and steps as the Settings sliders.
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val inner = PrototypeSelection.copy(alpha = .55f)
            PrototypeScrubCell(
                tag = CaptureTestTags.prototypePanelItem("highlight_threshold"), label = "Threshold",
                displayValue = "%.2f".format(java.util.Locale.US, highlight.threshold), value = highlight.threshold,
                defaultValue = HIGHLIGHT_THRESHOLD_DEFAULT, minimum = .5f, maximum = 2f, step = .05f,
                enabled = !quick.locked && tuning,
                onScrub = { onQuickEvent(CaptureQuickEvent.SetHighlightThreshold(it)) },
                onReset = { onQuickEvent(CaptureQuickEvent.SetHighlightThreshold(HIGHLIGHT_THRESHOLD_DEFAULT)) },
                onFinished = {}, modifier = Modifier.weight(1f), container = inner
            )
            PrototypeScrubCell(
                tag = CaptureTestTags.prototypePanelItem("highlight_compression"), label = "Compression",
                displayValue = highlight.compression.toInt().toString(), value = highlight.compression,
                defaultValue = highlight.compressionDefault, minimum = 0f, maximum = 300f, step = 5f,
                enabled = !quick.locked && tuning,
                onScrub = { onQuickEvent(CaptureQuickEvent.SetHighlightCompression(it)) },
                onReset = { onQuickEvent(CaptureQuickEvent.SetHighlightCompression(highlight.compressionDefault)) },
                onFinished = {}, modifier = Modifier.weight(1f), container = inner
            )
        }
    }
    val ranges = com.rawr.camera.settings.model.AutoKeyExposure.entries
    PrototypeSegmented(
        "dynamic_range", "Dynamic range", listOf("Off", "Low", "Medium", "Strong"), quick.dynamicRange.ordinal, !quick.locked
    ) { onQuickEvent(CaptureQuickEvent.SetDynamicRange(ranges[it])) }
    val levels = com.rawr.camera.settings.model.CaptureSharpeningLevel.entries
    PrototypeSegmented(
        "sharpening", "Capture sharpening", listOf("Off", "Low", "Med", "Sharp", "Max"),
        quick.captureSharpening?.let { levels.indexOf(it) + 1 } ?: 0, !quick.locked && photo
    ) { onQuickEvent(CaptureQuickEvent.SetCaptureSharpening(if (it == 0) null else levels[it - 1])) }
}

@Composable
private fun QuickToolsPage(
    state: CaptureUiState,
    dispatch: CaptureDispatch,
    videoLocked: Boolean,
    onOpenMonitoring: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRenderer: () -> Unit
) {
    val gridLabel = when (state.grid) {
        GridMode.Off -> "Off"
        GridMode.Thirds -> "Thirds"
        GridMode.FourByFour -> "4 × 4"
        GridMode.Cross -> "Cross"
    }
    val scopeLabel = when {
        ScopeType.Waveform in state.activeScopes -> "Waveform"
        ScopeType.Vectorscope in state.activeScopes -> "Vectorscope"
        else -> "Scopes off"
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PrototypeTile("grid", "Grid", Modifier.weight(1f), detail = gridLabel) {
            dispatch(SetCaptureGrid(GridMode.entries[(state.grid.ordinal + 1) % GridMode.entries.size]))
        }
        PrototypeTile("monitor", "Monitoring", Modifier.weight(1f), detail = scopeLabel, onClick = onOpenMonitoring)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PrototypeTile("renderer", "Renderer", Modifier.weight(1f), enabled = !videoLocked, onClick = onOpenRenderer)
        PrototypeTile("settings", "Settings", Modifier.weight(1f), enabled = !videoLocked, onClick = onOpenSettings)
    }
}

/**
 * A label with its choices as one segmented row; the selected choice is lifted, the rest stay flat.
 * [stacked] puts the label above the choices so a long list gets the full width.
 */
@Composable
private fun PrototypeSegmented(
    id: String,
    label: String,
    options: List<String>,
    selected: Int,
    enabled: Boolean,
    contained: Boolean = false,
    stacked: Boolean = false,
    optionEnabled: (Int) -> Boolean = { true },
    onSelect: (Int) -> Unit
) {
    val choices: @Composable (Modifier) -> Unit = { modifier ->
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            options.forEachIndexed { index, option ->
                val active = index == selected
                PrototypeButton(
                    tag = CaptureTestTags.prototypePanelItem("${id}_${option.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"),
                    description = "$label $option",
                    active = active,
                    role = Role.RadioButton,
                    enabled = enabled && optionEnabled(index),
                    modifier = Modifier.weight(1f).height(36.dp)
                        .background(if (active) PrototypeSelection else Color.Transparent, RoundedCornerShape(7.dp)),
                    onClick = { onSelect(index) }
                ) { PrototypeText(option, if (active) PrototypeTextColor else PrototypeMuted, emphasized = active) }
            }
        }
    }
    val frame = Modifier.fillMaxWidth().then(if (contained) Modifier else Modifier.background(PrototypeTile, TileShape))
        .alpha(if (enabled) 1f else .4f)
    if (stacked) {
        Column(frame.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)) {
            PrototypeText(label, PrototypeTextColor, maxLines = 1, emphasized = true)
            Spacer(Modifier.height(4.dp))
            choices(Modifier.fillMaxWidth())
        }
    } else {
        Row(frame.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PrototypeText(label, PrototypeTextColor, modifier = Modifier.width(96.dp), maxLines = 2, emphasized = true)
            choices(Modifier.weight(1f))
        }
    }
}

@Composable
internal fun PrototypeWhiteBalancePanel(
    state: CaptureUiState,
    dispatch: CaptureDispatch,
    onClose: () -> Unit,
    modifier: Modifier
) {
    PrototypePanelShell("White balance", CaptureTestTags.WB_PANEL, onClose, modifier) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 262.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (row in whiteBalanceChoices(state.capabilities.supportedWhiteBalanceModes).chunked(2)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { mode ->
                        PrototypeTile(
                            "wb_mode_${mode.name}", mode.label, Modifier.weight(1f),
                            active = mode == state.whiteBalanceMode,
                            enabled = mode != WhiteBalanceMode.ManualTempTint || state.capabilities.manualWhiteBalanceSupported
                        ) {
                            dispatch(SetWhiteBalanceMode(mode))
                            onClose()
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun PrototypeMonitoringPanel(
    state: CaptureUiState,
    dispatch: CaptureDispatch,
    onClose: () -> Unit,
    modifier: Modifier
) {
    PrototypePanelShell("Monitoring", CaptureTestTags.MONITOR_PANEL, onClose, modifier) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Scope and its style are one control: Off / Luma / RGB, so the style is never detached from the waveform.
            val waveformOn = ScopeType.Waveform in state.activeScopes
            PrototypeSegmented(
                "waveform", "Waveform", listOf("Off", "Luma", "RGB"),
                if (!waveformOn) 0 else if (state.waveformMode == WaveformMode.Luma) 1 else 2, true
            ) { choice ->
                if ((choice != 0) != waveformOn) dispatch(ToggleScope(ScopeType.Waveform))
                val wanted = if (choice == 2) WaveformMode.RgbOverlay else WaveformMode.Luma
                if (choice != 0 && wanted != state.waveformMode) dispatch(ToggleWaveformMode)
            }
            PrototypeSegmented(
                "vectorscope", "Vectorscope", listOf("Off", "On"),
                if (ScopeType.Vectorscope in state.activeScopes) 1 else 0, true
            ) { choice ->
                if ((choice == 1) != (ScopeType.Vectorscope in state.activeScopes)) dispatch(ToggleScope(ScopeType.Vectorscope))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PrototypeTile("peaking", "Peaking", Modifier.weight(1f), active = OverlayMode.Peaking in state.armedOverlays) {
                    dispatch(ToggleOverlayArmed(OverlayMode.Peaking))
                }
                PrototypeTile("raw_highlights", "Raw highlights", Modifier.weight(1f), active = OverlayMode.RawHighlights in state.armedOverlays) {
                    dispatch(ToggleOverlayArmed(OverlayMode.RawHighlights))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PrototypeTile("tonemap_shadows", "Tonemap shadows", Modifier.weight(1f), active = OverlayMode.TonemapShadows in state.armedOverlays) {
                    dispatch(ToggleOverlayArmed(OverlayMode.TonemapShadows))
                }
                PrototypeTile("false_color", "False color", Modifier.weight(1f), active = state.falseColorManual) {
                    dispatch(ToggleFalseColor)
                }
            }
        }
    }
}

@Composable
internal fun PrototypeTile(
    id: String,
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean? = null,
    enabled: Boolean = true,
    detail: String? = null,
    onClick: () -> Unit
) {
    PrototypeButton(
        tag = CaptureTestTags.prototypePanelItem(id),
        description = if (detail == null) label else "$label, $detail",
        active = active,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp).background(if (active == true) PrototypeSelection else PrototypeTile, TileShape),
        onClick = onClick
    ) {
        Column(
            Modifier.align(Alignment.CenterStart).padding(horizontal = 8.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            PrototypeText(label, if (enabled) PrototypeTextColor else PrototypeMuted, maxLines = 2)
            if (detail != null) PrototypeText(detail, PrototypeMuted, size = 10)
        }
    }
}

internal enum class SliderHaptic { None, Tick, Detent }

/**
 * Same feel as the strip scrubs: a soft tick roughly every 1/40th of the range (at least five steps), and a
 * firmer detent when the thumb lands on either end or on the default value.
 */
internal class SliderHapticGate(
    private val range: ClosedFloatingPointRange<Float>,
    steps: Int,
    private val default: Float,
    private var last: Float
) {
    private val span = range.endInclusive - range.start
    private val unit = span / (steps + 1)
    private val every = maxOf(unit * 5f, span / 40f)

    private fun near(a: Float, b: Float) = kotlin.math.abs(a - b) < unit * .01f

    /** After a reset from outside the slider, so the next move compares against the new value. */
    fun sync(value: Float) { last = value }

    fun onChange(value: Float): SliderHaptic {
        val landmark = near(value, range.start) || near(value, range.endInclusive) || near(value, default)
        return when {
            landmark && !near(value, last) -> { last = value; SliderHaptic.Detent }
            kotlin.math.abs(value - last) >= every -> { last = value; SliderHaptic.Tick }
            else -> SliderHaptic.None
        }
    }
}
