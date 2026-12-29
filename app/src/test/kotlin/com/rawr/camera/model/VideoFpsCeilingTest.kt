package com.rawr.camera.model

import com.rawr.camera.architecture.CaptureReducer
import com.rawr.camera.architecture.CycleVideoFps
import com.rawr.camera.architecture.videoFpsChoices
import com.rawr.camera.fixtures.CaptureFixtures
import com.rawr.camera.video.VideoAspect
import com.rawr.camera.video.VideoFrameSize
import com.rawr.camera.video.VideoResolutionMode
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VideoFpsCeilingTest {
    private fun cycle(max: Int, fps: Int) = CaptureReducer.reduce(
        CaptureUiState(CaptureFixtures.baseline().copy(videoFpsMax = max)).copy(videoFps = fps), CycleVideoFps
    ).videoFps

    @Test
    fun sixtyIsOfferedOnlyWhereTheLensRunsIt() {
        assertEquals(listOf(24, 30, 60), videoFpsChoices(60))
        assertEquals(listOf(24, 30), videoFpsChoices(30))
        assertEquals(listOf(24, 30), videoFpsChoices(0))
        assertEquals(listOf(30, 60, 24), listOf(cycle(60, 24), cycle(60, 30), cycle(60, 60)))
        assertEquals(listOf(30, 24, 24), listOf(cycle(30, 24), cycle(30, 30), cycle(30, 60)))
    }

    @Test
    fun openGateRecordsTheHighFpsImageArea() {
        val camera = JSONObject("""{"rawWidth":4080,"rawHeight":3060,"keptWidth":4080,"keptHeight":3060,
            "keptWidthHighFps":3840,"keptHeightHighFps":2160}""")
        fun size(mode: VideoResolutionMode, fps: Int) = mode.resolve(camera, VideoAspect.Native, fps)
        assertEquals(VideoFrameSize(4080, 3060), size(VideoResolutionMode.OPEN_GATE, 30))
        assertEquals(VideoFrameSize(3840, 2160), size(VideoResolutionMode.OPEN_GATE, 60))
        assertEquals(VideoFrameSize(3840, 2160), size(VideoResolutionMode.UHD4K, 60))
    }
}
