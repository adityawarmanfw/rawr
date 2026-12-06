package com.rawr.camera.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rawr.camera.architecture.CaptureDispatch
import com.rawr.camera.architecture.SetExposureCandidate
import com.rawr.camera.model.*

@Composable
internal fun ExposureArea(state: CaptureUiState, dispatch: CaptureDispatch) {
    val owners = state.exposureOwners()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CaptureDimens.ControlGap)) {
        owners.forEach { parameter ->
            ExposureScrub(parameter, state, dispatch, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ExposureScrub(
    parameter: ExposureParameter,
    state: CaptureUiState,
    dispatch: CaptureDispatch,
    modifier: Modifier
) {
    val capability = state.capabilities.capabilityFor(parameter)
    val index = state.requestedCandidateIndexFor(parameter)
    val latestCommittedIndex by rememberUpdatedState(index)
    val latestRequestedId by rememberUpdatedState(state.requestedCandidateIdFor(parameter))
    val labels = capability.labelsAround(state.requestedCandidateIdFor(parameter))
    val title = parameter.displayLabel
    val prototype = state.captureLayout == CaptureControlLayout.Prototype
    val haptics = LocalCaptureHaptics.current
    val isEv = parameter == ExposureParameter.Ev
    val zeroEvId = if (isEv) capability.zeroEvCandidateId() else null
    val zeroEvIndex = if (isEv && zeroEvId != null) capability.indexOf(zeroEvId).takeIf { it >= 0 } else null

    // Shutter/ISO use a dense backend grid so dragging feels continuous, while the
    // conventional 1/3-stop values act as magnetic detents. EV keeps the device's
    // native discrete compensation steps.
    var residualPx by remember(parameter, capability) { mutableFloatStateOf(0f) }
    var steppedPx by remember(parameter, capability) { mutableFloatStateOf(0f) }
    var dragging by remember(parameter, capability) { mutableStateOf(false) }
    var gestureIndex by remember(parameter, capability) { mutableIntStateOf(index) }
    val dragOffsetPx = steppedPx + residualPx
    val animatedTrackOffsetPx by animateFloatAsState(
        targetValue = if (dragging) dragOffsetPx else steppedPx,
        animationSpec = if (dragging) snap() else spring(dampingRatio = .78f, stiffness = 720f),
        label = "exposure-track-snap"
    )
    // The scale moves opposite the gesture beneath a fixed center index.
    val renderedTrackOffsetPx = -(if (dragging) dragOffsetPx else animatedTrackOffsetPx)

    Box(
        modifier
            .height(CaptureDimens.ExposureControlHeight)
            .testTag(
                when (parameter) {
                    ExposureParameter.Shutter -> CaptureTestTags.EXPOSURE_SCRUB_SHUTTER
                    ExposureParameter.Iso -> CaptureTestTags.EXPOSURE_SCRUB_ISO
                    ExposureParameter.Ev -> CaptureTestTags.EXPOSURE_SCRUB_EV
                }
            )
            .captureRulerSurface(prototype).tapBesideValueToStep(
                onValueDoubleTap = if (isEv && zeroEvId != null && zeroEvIndex != null) ({
                    // Double-tap on the value resets EV to exactly +0.0. Drag movement cancels the tap, so a scrub
                    // never triggers a reset.
                    if (!dragging) {
                        haptics.selection()
                        gestureIndex = zeroEvIndex
                        residualPx = 0f
                        steppedPx = 0f
                        if (latestRequestedId != zeroEvId) dispatch(SetExposureCandidate(parameter, zeroEvId))
                    }
                }) else null
            ) { direction ->
                val target = capability.steppedIndex(latestCommittedIndex, direction)
                if (target != latestCommittedIndex) {
                    haptics.sliderTick()
                    gestureIndex = target
                    residualPx = 0f
                    steppedPx = 0f
                    dispatch(SetExposureCandidate(parameter, capability.candidates[target].id))
                }
            }.pointerInput(state.orientation, parameter, capability) {
                val detentPx = CaptureDimens.ExposureDetentSpacing.toPx()
                // Shutter/ISO use a dense 1/24-EV backend grid. One conventional
                // 1/3-stop interval therefore spans eight fine candidates. EV remains
                // on its device-advertised discrete grid and keeps the original spacing.
                val magnetic = capability.magneticSnapAnchorIds.isNotEmpty()
                val fineStepPx = if (magnetic) detentPx / 8f else detentPx
                val magneticReleasePx = if (magnetic) fineStepPx * 2.25f else fineStepPx
                detectDragGestures(
                    onDragStart = {
                        dragging = true
                        gestureIndex = latestCommittedIndex
                        residualPx = 0f
                        steppedPx = if (isEv) 0f else animatedTrackOffsetPx % detentPx
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        val result = detentScrub(
                            index = gestureIndex,
                            trackOffsetPx = residualPx,
                            // Physical landscape maps to this same local horizontal axis.
                            deltaPx = drag.x,
                            lastIndex = capability.candidates.lastIndex,
                            fineStepPx = fineStepPx,
                            magneticReleasePx = magneticReleasePx,
                            magnetic = magnetic,
                            isAnchor = { capability.candidates[it].id in capability.magneticSnapAnchorIds }
                        ) { next, detent ->
                            if (isEv) dispatch(SetExposureCandidate(parameter, capability.candidates[next].id))
                            if (detent) haptics.detent()
                        }
                        if (!isEv && result.index != gestureIndex) {
                            dispatch(SetExposureCandidate(parameter, capability.candidates[result.index].id))
                        }
                        gestureIndex = result.index
                        // Fine stops move the drawn scale by less than a full tick interval.
                        if (!isEv) steppedPx += result.steppedDistancePx
                        residualPx = result.trackOffsetPx
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false }
                )
            }.semantics {
                contentDescription =
                    "$title scrub. ${labels.current}. Previous anchor ${labels.previousAnchor}. Next anchor ${labels.nextAnchor}. ${if (state.orientation == Orientation.Portrait) "Right" else "Up"} is brighter." +
                        if (isEv) " Double tap to reset." else ""
            }
    ) {
        ReferenceExposureRail(
            title = title,
            current = labels.current,
            previous = labels.previousAnchor,
            next = labels.nextAnchor,
            atMinimum = index == 0,
            atMaximum = index == capability.candidates.lastIndex,
            trackOffsetPx = renderedTrackOffsetPx,
            modifier = Modifier.matchParentSize(),
            prototype = prototype
        )
    }
}

/** Half the width of the zone around the centre value that tap-to-step leaves alone. */
internal val RulerValueHalfWidth = 36.dp

/** Which way a tap at [x] steps: left of the centre value lowers, right raises, null on the value itself. */
internal fun rulerTapDirection(x: Float, width: Float, valueHalfWidthPx: Float): Int? = when {
    x < width / 2f - valueHalfWidthPx -> -1
    x > width / 2f + valueHalfWidthPx -> 1
    else -> null
}

/**
 * Tap beside the centre value to step by one: left lowers, right raises, applied on release so it feels instant
 * (a double-tap steps twice). Taps on the value itself never step; a double-tap there runs [onValueDoubleTap].
 * One detector does both, because two tap detectors on a node consume each other's touch-up.
 */
internal fun Modifier.tapBesideValueToStep(
    enabled: Boolean = true,
    onValueDoubleTap: (() -> Unit)? = null,
    onStep: (Int) -> Unit
): Modifier = if (!enabled) this else pointerInput(onValueDoubleTap != null) {
    val half = RulerValueHalfWidth.toPx()
    detectTapGestures(
        onPress = { offset ->
            if (tryAwaitRelease()) rulerTapDirection(offset.x, size.width.toFloat(), half)?.let(onStep)
        },
        onDoubleTap = { offset ->
            if (rulerTapDirection(offset.x, size.width.toFloat(), half) == null) onValueDoubleTap?.invoke()
        }
    )
}

/** One step along the candidates; shutter/ISO move between the conventional 1/3-stop anchors, not the dense grid. */
private fun DiscreteExposureCapability.steppedIndex(from: Int, direction: Int): Int {
    var i = (from + direction).coerceIn(0, candidates.lastIndex)
    if (magneticSnapAnchorIds.isEmpty()) return i
    while (i in 1 until candidates.lastIndex && candidates[i].id !in magneticSnapAnchorIds) i += direction
    return i.coerceIn(0, candidates.lastIndex)
}

@Composable
internal fun Modifier.captureRulerSurface(prototype: Boolean): Modifier {
    val shape = RoundedCornerShape(CaptureDimens.ExposureCornerRadius)
    val clipped = clip(shape)
    if (!prototype) return clipped.captureControlSurface(shape = shape, textureStrength = .9f)

    return clipped.background(Color.Black.copy(alpha = .31f), shape).drawWithCache {
        val edge = Color(0xFF52585B)
        val fade = minOf(24.dp.toPx() / size.width, .5f)
        val brush = Brush.horizontalGradient(
            0f to edge, fade to Color.Transparent, 1f - fade to Color.Transparent, 1f to edge
        )
        val width = .9.dp.toPx()
        val corner = CornerRadius(CaptureDimens.ExposureCornerRadius.toPx() - width / 2)
        onDrawWithContent {
            drawContent()
            drawRoundRect(
                brush, Offset(width / 2, width / 2), Size(size.width - width, size.height - width),
                corner, style = Stroke(width)
            )
        }
    }
}

@Composable
internal fun ReferenceExposureRail(
    title: String,
    current: String,
    previous: String,
    next: String,
    atMinimum: Boolean,
    atMaximum: Boolean,
    trackOffsetPx: Float,
    modifier: Modifier = Modifier,
    prototype: Boolean = false
) {
    val font = if (prototype) PrototypeLabelStyle.fontFamily else CaptureMono
    val textStyle = if (prototype) LocalTextStyle.current.merge(ViewfinderTextStyle) else LocalTextStyle.current
    val anchorColor = Color.White.copy(alpha = if (prototype) .72f else .52f)
    Box(modifier) {
        ExposureRailMarks(
            atMinimum = atMinimum,
            atMaximum = atMaximum,
            trackOffsetPx = trackOffsetPx,
            modifier = Modifier.matchParentSize(),
            prototype = prototype
        )

        // The reference leaves a genuine visual void in the middle of the tick rail.
        // The parameter and selected value sit in that void rather than being layered
        // on top of a continuous slider line.
        Column(
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .width(CaptureDimens.ExposureCenterGap),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                title,
                color = Color.White.copy(alpha = if (prototype) .82f else .66f),
                style = textStyle,
                fontFamily = font,
                fontWeight = FontWeight.Medium,
                fontSize = 7.sp,
                lineHeight = 7.sp,
                letterSpacing = .35.sp
            )
            Text(
                current,
                color = Color.White.copy(alpha = .98f),
                style = textStyle,
                fontFamily = font,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                lineHeight = 13.sp,
                maxLines = 1
            )
        }

        Text(
            previous,
            color = anchorColor,
            style = textStyle,
            fontFamily = font,
            fontSize = 8.sp,
            lineHeight = 9.sp,
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = CaptureDimens.ExposureHorizontalInset, bottom = 2.dp)
        )
        Text(
            next,
            color = anchorColor,
            style = textStyle,
            fontFamily = font,
            fontSize = 8.sp,
            lineHeight = 9.sp,
            modifier =
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = CaptureDimens.ExposureHorizontalInset, bottom = 2.dp)
        )
    }
}

@Composable
private fun ExposureRailMarks(
    atMinimum: Boolean,
    atMaximum: Boolean,
    trackOffsetPx: Float,
    modifier: Modifier,
    prototype: Boolean
) {
    Canvas(modifier) {
        val inset = CaptureDimens.ExposureHorizontalInset.toPx()
        val left = inset
        val right = size.width - inset
        val center = size.width / 2f
        val halfGap = CaptureDimens.ExposureCenterGap.toPx() / 2f
        val gapLeft = center - halfGap
        val gapRight = center + halfGap
        val railCenterY = CaptureDimens.ExposureRailCenterY.toPx()
        val detent = CaptureDimens.ExposureDetentSpacing.toPx()
        val minor = detent / 3f
        val tickWidth = .9.dp.toPx()
        val shadowSpread = .65.dp.toPx()

        fun drawMark(x: Float, top: Float, width: Float, height: Float, color: Color) {
            val left = x - width / 2f
            if (prototype) {
                drawRoundRect(
                    color = Color.Black.copy(alpha = .75f),
                    topLeft = Offset(left - shadowSpread, top - shadowSpread),
                    size = Size(width + 2 * shadowSpread, height + 2 * shadowSpread),
                    cornerRadius = CornerRadius(width / 2f + shadowSpread)
                )
            }
            drawRoundRect(color, Offset(left, top), Size(width, height), CornerRadius(width / 2f))
        }

        fun drawSegment(from: Float, to: Float, skip: Boolean) {
            if (skip || to <= from) return
            // Draw a denser mechanical scale that translates continuously with the drag.
            // Major ticks land at each discrete capability detent; minor ticks interpolate.
            var x = center + trackOffsetPx % detent
            var n = 0
            while (x > from - detent) {
                x -= minor
                n--
            }
            while (x < to + detent) {
                if (x in from..to) {
                    val major = n % 3 == 0
                    val h =
                        (if (major) CaptureDimens.ExposureMajorTickHeight else CaptureDimens.ExposureMinorTickHeight)
                            .toPx()
                    val opacity = if (prototype) {
                        if (major) .86f else .54f
                    } else {
                        if (major) .72f else .38f
                    }
                    drawMark(x, railCenterY - h / 2f, tickWidth, h, Color.White.copy(alpha = opacity))
                }
                x += minor
                n++
            }
        }

        // Capability endpoints are properties of the committed value, not of the
        // transient drag offset. Keep the impossible side completely absent for the
        // whole gesture while the committed index is at min/max. Only after the user
        // crosses a real detent and commits the adjacent capability value may that side
        // of the rail appear. This also prevents touch-slop/jitter on pointer-down from
        // flashing phantom ticks at an endpoint.
        drawSegment(left, gapLeft, skip = atMinimum)
        drawSegment(gapRight, right, skip = atMaximum)

        val markerWidth = 1.4.dp.toPx()
        val markerColor = CaptureColors.Accent.copy(alpha = .96f)
        val topStart = CaptureDimens.ExposureIndexTop.toPx()
        val topEnd = CaptureDimens.ExposureIndexTopEnd.toPx()
        val bottomStart = CaptureDimens.ExposureIndexBottomStart.toPx()
        val bottomEnd = CaptureDimens.ExposureIndexBottom.toPx()

        // Split center index from the reference: the selected label/value owns the empty
        // center gap, with a short warm index entering from above and below.
        drawMark(center, topStart, markerWidth, topEnd - topStart, markerColor)
        drawMark(center, bottomStart, markerWidth, bottomEnd - bottomStart, markerColor)
    }
}
