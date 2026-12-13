package com.rawr.camera.settings.model

import org.junit.Assert.assertEquals
import org.junit.Test

class FlashModeTest {
    @Test fun aTapCyclesOffOnAuto() {
        assertEquals(FlashMode.On, FlashMode.Off.tapped())
        assertEquals(FlashMode.Auto, FlashMode.On.tapped())
        assertEquals(FlashMode.Off, FlashMode.Auto.tapped())
    }

    @Test fun aTapLeavesALitTorchForOff() {
        assertEquals(FlashMode.Off, FlashMode.Torch.tapped())
    }

    @Test fun aLongPressLightsTheTorchOrPutsItOut() {
        assertEquals(FlashMode.Torch, FlashMode.Off.longPressed())
        assertEquals(FlashMode.Torch, FlashMode.Auto.longPressed())
        assertEquals(FlashMode.Torch, FlashMode.On.longPressed())
        assertEquals(FlashMode.Off, FlashMode.Torch.longPressed())
    }
}
