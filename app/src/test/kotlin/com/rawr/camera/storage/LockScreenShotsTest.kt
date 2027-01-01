package com.rawr.camera.storage

import android.net.Uri
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LockScreenShotsTest {
    @Test fun everyFileOfThisSessionsShotsIsKeptNewestShotFirstJpegFirst() {
        var now = 100L
        val shots = LockScreenShots { now }
        shots.startSession()
        val jpeg = Uri.parse("content://shots/1.jpg")
        val dng = Uri.parse("content://shots/1.dng")
        val merged = Uri.parse("content://shots/1-merged.dng")
        val second = Uri.parse("content://shots/2.dng")

        shots.add(Uri.parse("content://shots/before-lock.jpg"), 99L, jpeg = true)
        shots.add(Uri.parse("content://shots/recovered.jpg"), null, jpeg = true)
        shots.add(dng, 110L, jpeg = false)
        shots.add(second, 120L, jpeg = false)
        shots.add(merged, 110L, jpeg = false)
        shots.add(jpeg, 110L, jpeg = true)
        assertEquals(listOf(second, jpeg, dng, merged), shots.newestFirst.value)

        now = 200L
        shots.startSession()
        shots.add(second, 120L, jpeg = false)
        assertEquals(emptyList<Uri>(), shots.newestFirst.value)
    }
}
