package com.rawr.camera.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.rawr.camera.model.Orientation

/** Keeps a control's content upright while the phone is held sideways (the Activity stays portrait). */
internal fun Modifier.uprightInLandscape(orientation: Orientation): Modifier =
    if (orientation == Orientation.Landscape) graphicsLayer(rotationZ = 90f) else this
