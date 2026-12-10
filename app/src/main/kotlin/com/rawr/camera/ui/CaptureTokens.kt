package com.rawr.camera.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.rawr.camera.model.GlowColor
import com.rawr.camera.model.GlowStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/**
 * The accent colour of the capture screen: what is on, selected, changed or glowing. The user picks it in
 * Customize ([GlowColor]); the capture screen provides it, and screens that don't get the default.
 */
internal val LocalGlowStyle = staticCompositionLocalOf { GlowStyle.Soft }
internal val LocalCaptureAccent = staticCompositionLocalOf { Color(GlowColor.Ember.argb) }

internal object CaptureColors {
    val Background = Color(0xFF020202)
    val Surface = Color(0xFF080808)
    val Panel = Color(0xFF101010)
    val Accent: Color
        @Composable @ReadOnlyComposable get() = LocalCaptureAccent.current
    /** A pale tint of [Accent], for accented text that must stay easy to read. */
    val AccentSoft: Color
        @Composable @ReadOnlyComposable get() = lerp(LocalCaptureAccent.current, Color.White, .62f)
    val Danger = Color(0xFFFF6961)
    val Success = Color(0xFF65D17A)
    val KeyFill = Color(0xFF0B0C0D)

    val GlassTop = Color(0xFF171A1C).copy(alpha = .42f)
    val GlassMiddle = Color(0xFF090B0D).copy(alpha = .76f)
    val GlassBottom = Color(0xFF020304).copy(alpha = .88f)
    val GlassBorderActive: Color
        @Composable @ReadOnlyComposable get() = Accent.copy(alpha = .30f)

    val Line = Color.White.copy(alpha = .085f)
    val StrongLine = Color.White.copy(alpha = .14f)
    val Muted = Color.White.copy(alpha = .46f)
}

internal object CaptureDimens {
    val TopBarHeight = 44.dp
    val MonitorHeight = 12.dp
    val QuickRowHeight = 38.dp
    val ExposureControlHeight = QuickRowHeight
    val ViewfinderHorizontalPadding = 12.dp
    val ViewfinderBottomPadding = 10.dp
    val ControlGap = 6.dp
    /** White STOP square inside the record ring while recording. */
    val VideoStopInner = 30.dp
    val ScopeCompactWidth = 112.dp
    val ScopeCompactHeight = 84.dp

    val ExposureMinorTickHeight = 6.dp
    val ExposureMajorTickHeight = 10.dp
    val ExposureHorizontalInset = 12.dp
    val ExposureCenterGap = 62.dp
    val ExposureRailCenterY = 19.dp
    val ExposureIndexTop = 2.dp
    val ExposureIndexTopEnd = 6.dp
    val ExposureIndexBottomStart = 32.dp
    val ExposureIndexBottom = 36.dp
    val ExposureDetentSpacing = 24.dp
    val GlassControlRadius = 11.dp

    // Viewfinder param row (ISO · SS · EV · WB · AF): value above, label below.
    val ParamRowHeight = 46.dp
    val ParamRowEdgeInset = 8.dp
    val ParamColumnWeights = listOf(1f, 1f, 1f, 1.15f, 1f)
    val ParamRadius = 12.dp
    val PillHeight = 48.dp
    val CompactPillMinWidth = 56.dp
}

internal val CaptureMono = FontFamily.Monospace
