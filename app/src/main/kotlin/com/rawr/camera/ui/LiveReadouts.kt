package com.rawr.camera.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import com.rawr.camera.model.CaptureUiState
import com.rawr.camera.model.ExposureAppliedState
import com.rawr.camera.model.WhiteBalanceMode

/** The applied exposure and lens position the camera last reported. */
internal data class LiveReadouts(
    val exposureApplied: ExposureAppliedState,
    val focusDiopters: Float?,
    val whiteBalanceTemperatureK: Int,
    val whiteBalanceTint: Int
)

internal fun CaptureUiState.liveReadouts() = LiveReadouts(exposureApplied, focus.appliedFocusDiopters, whiteBalanceTemperatureK, whiteBalanceTint)

/**
 * The camera's applied exposure and lens position change with every capture result under auto exposure and focus.
 * They are handed to the few controls that show them through this holder instead of through [CaptureUiState], so a
 * tick recomposes those controls and not the whole screen. Null (previews, tests) means the state carries them.
 */
internal val LocalLiveReadouts = staticCompositionLocalOf<State<LiveReadouts>?> { null }

/** [this] with the live applied exposure and lens position merged in; reads the holder, so call it in the leaf. */
@Composable
internal fun CaptureUiState.withLiveReadouts(): CaptureUiState {
    val live = LocalLiveReadouts.current?.value ?: return this
    // Manual white balance is the user's own value, which the state keeps; only the auto estimate is live.
    val auto = whiteBalanceMode == WhiteBalanceMode.Auto
    return copy(
        exposureApplied = live.exposureApplied,
        focus = focus.copy(appliedFocusDiopters = live.focusDiopters),
        whiteBalanceTemperatureK = if (auto) live.whiteBalanceTemperatureK else whiteBalanceTemperatureK,
        whiteBalanceTint = if (auto) live.whiteBalanceTint else whiteBalanceTint
    )
}

/** What the screen state holds in place of the live readouts: constant, so a tick leaves it equal. */
internal fun CaptureUiState.withoutLiveReadouts(): CaptureUiState {
    val auto = whiteBalanceMode == WhiteBalanceMode.Auto
    return copy(
        exposureApplied = ExposureAppliedState.pending(),
        focus = focus.copy(appliedFocusDiopters = null),
        whiteBalanceTemperatureK = if (auto) WhiteBalanceMode.TEMP_DEFAULT_K else whiteBalanceTemperatureK,
        whiteBalanceTint = if (auto) 0 else whiteBalanceTint,
        autoWhiteBalanceTemperatureK = null,
        autoWhiteBalanceTint = null
    )
}
