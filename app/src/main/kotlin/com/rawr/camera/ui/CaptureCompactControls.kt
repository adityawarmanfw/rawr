package com.rawr.camera.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import com.rawr.camera.ui.icons.outlined.Iso
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rawr.camera.architecture.CaptureDispatch
import com.rawr.camera.architecture.CaptureFilmEvent
import com.rawr.camera.architecture.CaptureQuickEvent
import com.rawr.camera.model.CaptureUiState
import com.rawr.camera.model.ExposureParameter
import com.rawr.camera.model.FilmSimQuickState
import com.rawr.camera.model.RenderProfileQuickState
import com.rawr.camera.model.ViewfinderQuickState

/** The scrubbable ISO · SS · EV · WB · AF row over the viewfinder bottom. */
@Composable
internal fun CompactParamRow(
    state: CaptureUiState,
    dispatch: CaptureDispatch,
    modifier: Modifier = Modifier,
    onScrub: ((PrototypeRulerPanel) -> Unit)? = null
) {
    val weights = CaptureDimens.CompactParamColumnWeights
    val selectExposure: () -> Unit = { onScrub?.invoke(PrototypeRulerPanel.Exposure) }
    Row(
        modifier
            .fillMaxWidth()
            .height(CaptureDimens.CompactParamTwoLineHeight)
            .padding(horizontal = CaptureDimens.CompactParamRowEdgeInset)
            .testTag(CaptureTestTags.COMPACT_PARAM_ROW),
        horizontalArrangement = Arrangement.spacedBy(CaptureDimens.ControlGap)
    ) {
        CompactExposureButton(ExposureParameter.Iso, state, dispatch, Modifier.weight(weights[0]).fillMaxHeight(), selectExposure)
        CompactExposureButton(ExposureParameter.Shutter, state, dispatch, Modifier.weight(weights[1]).fillMaxHeight(), selectExposure)
        CompactExposureButton(ExposureParameter.Ev, state, dispatch, Modifier.weight(weights[2]).fillMaxHeight(), selectExposure)
        CompactWbButton(state, dispatch, Modifier.weight(weights[3]).fillMaxHeight()) { onScrub?.invoke(PrototypeRulerPanel.WhiteBalance) }
        CompactFocusButton(state, dispatch, Modifier.weight(weights[4]).fillMaxHeight())
    }
}
