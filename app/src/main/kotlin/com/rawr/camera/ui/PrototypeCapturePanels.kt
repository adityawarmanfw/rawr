package com.rawr.camera.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rawr.camera.architecture.*
import com.rawr.camera.model.*
import com.rawr.camera.settings.model.SelfTimer

private val PrototypePanel = Color(0xFF0D0F10)
internal val PrototypeTile = Color(0xFF1D2022)
private val PrototypeSelection = Color(0xFF343638)
internal val PrototypeTextColor = Color(0xFFECEDED)
internal val PrototypeMuted = Color(0xFF9A9DA0)
private val TileShape = RoundedCornerShape(9.dp)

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

@Composable
internal fun PrototypeText(
    label: String,
    color: Color = PrototypeTextColor,
    orientation: Orientation = Orientation.Portrait,
    modifier: Modifier = Modifier,
    size: Int = 12,
    maxLines: Int = 1,
    overPreview: Boolean = false,
    emphasized: Boolean = false
) {
    Text(
        label.uppercase(), modifier.uprightInLandscape(orientation),
        style = PrototypeLabelStyle.copy(
            fontSize = size.sp,
            fontWeight = if (emphasized) FontWeight.SemiBold else PrototypeLabelStyle.fontWeight,
            shadow = if (overPreview) ViewfinderTextStyle.shadow else null
        ),
        color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis
    )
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
            PrototypeText(title, size = 15, modifier = Modifier.padding(start = 2.dp))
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

@Composable
internal fun PrototypeQuickControls(
    state: CaptureUiState,
    dispatch: CaptureDispatch,
    videoLocked: Boolean,
    onClose: () -> Unit,
    onAutoExposure: () -> Unit,
    onOpenWhiteBalance: () -> Unit,
    onOpenMonitoring: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRenderer: () -> Unit,
    modifier: Modifier
) {
    PrototypePanelShell("Quick controls", CaptureTestTags.PROTOTYPE_DRAWER, onClose, modifier, drawer = true) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (state.captureMode == CaptureMode.Photo) {
                val dngOnly = state.capabilities.dngOnly
                val format = CaptureOutputFormat.from(state.dngEnabled, state.jpegEnabled, dngOnly)
                Row(
                    Modifier.fillMaxWidth().background(PrototypeTile, TileShape).padding(start = 8.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PrototypeText("Output", PrototypeMuted)
                    PrototypeTile(
                        "output", format.label, enabled = !dngOnly,
                        onClick = { dispatch(CycleOutputFormat) }
                    )
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PrototypeTile("resolution", state.videoResolution.label, Modifier.weight(1f), enabled = !videoLocked) {
                        dispatch(CycleVideoResolution)
                    }
                    PrototypeTile("fps", "${state.videoFps} FPS", Modifier.weight(1f), enabled = !videoLocked) {
                        dispatch(CycleVideoFps)
                    }
                    PrototypeTile("log", "LOG", Modifier.weight(1f), active = state.videoLogEnabled, enabled = !videoLocked) {
                        dispatch(ToggleVideoLog)
                    }
                }
            }
            PrototypeText("Self-timer", PrototypeMuted, modifier = Modifier.padding(start = 2.dp, top = 4.dp), size = 10)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SelfTimer.entries.forEach { timer ->
                    PrototypeTile(
                        "timer_${timer.seconds}", timer.shortLabel,
                        modifier = Modifier.weight(1f),
                        active = state.selfTimer == timer,
                        enabled = !videoLocked
                    ) { dispatch(SetCaptureSelfTimer(timer)) }
                }
            }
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
                PrototypeTile("wb_presets", "White balance", Modifier.weight(1f), detail = state.whiteBalanceMode.label, onClick = onOpenWhiteBalance)
                if (ExposureMode.Auto in state.capabilities.supportedExposureModes) {
                    PrototypeTile(
                        "auto_exposure", "Auto exposure", Modifier.weight(1f),
                        active = state.exposureControl.mode == ExposureMode.Auto,
                        onClick = onAutoExposure
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PrototypeTile("renderer", "Renderer", Modifier.weight(1f), enabled = !videoLocked, onClick = onOpenRenderer)
                PrototypeTile("settings", "Settings", Modifier.weight(1f), enabled = !videoLocked, onClick = onOpenSettings)
            }
        }
    }
}

@Composable
internal fun PrototypeLensPicker(
    group: PhysicalLensGroup,
    selectedLensId: String,
    onSelect: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier
) {
    PrototypePanelShell(group.label, CaptureTestTags.PROTOTYPE_LENS_PICKER, onClose, modifier) {
        val lenses = group.lenses
        val start = (lenses.indexOfFirst { it.id == selectedLensId } - 2).coerceAtLeast(0)
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max = 258.dp).testTag(CaptureTestTags.prototypePanelItem("lens_options")),
            state = rememberLazyListState(initialFirstVisibleItemIndex = start),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(lenses, key = { it.id }) { lens ->
                PrototypeTile(
                    id = "lens_option_${lens.id}",
                    label = lens.displayName,
                    modifier = Modifier.fillMaxWidth(),
                    active = lens.id == selectedLensId
                ) { onSelect(lens.id) }
            }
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
            val modes = listOf(WhiteBalanceMode.Auto, WhiteBalanceMode.ManualTempTint) +
                WhiteBalanceMode.entries.filter { it != WhiteBalanceMode.Auto && it in state.capabilities.supportedWhiteBalanceModes }
            for (row in modes.chunked(2)) {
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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PrototypeTile("waveform", "Waveform", Modifier.weight(1f), active = ScopeType.Waveform in state.activeScopes) {
                    dispatch(ToggleScope(ScopeType.Waveform))
                }
                PrototypeTile("vectorscope", "Vectorscope", Modifier.weight(1f), active = ScopeType.Vectorscope in state.activeScopes) {
                    dispatch(ToggleScope(ScopeType.Vectorscope))
                }
            }
            PrototypeTile(
                "waveform_mode", "Waveform style", Modifier.fillMaxWidth(),
                detail = if (state.waveformMode == WaveformMode.Luma) "Luma" else "RGB"
            ) { dispatch(ToggleWaveformMode) }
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
private fun PrototypeTile(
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
