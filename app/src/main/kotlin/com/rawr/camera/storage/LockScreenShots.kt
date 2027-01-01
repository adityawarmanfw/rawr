package com.rawr.camera.storage

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The files of the current lock screen session's shots: all the lock screen camera may show over the keyguard. A shot
 * belongs to the session by when the shutter was pressed, so one pressed before locking and saved after stays out.
 */
class LockScreenShots(private val clockNs: () -> Long = android.os.SystemClock::elapsedRealtimeNanos) {
    private val byPress = java.util.TreeMap<Long, List<Uri>>()
    private var startedAtNs = Long.MAX_VALUE
    private val mutableNewestFirst = MutableStateFlow(emptyList<Uri>())
    val newestFirst: StateFlow<List<Uri>> = mutableNewestFirst.asStateFlow()

    val inSession: Boolean @Synchronized get() = startedAtNs != Long.MAX_VALUE

    fun startSession() = reset(clockNs())

    fun endSession() = reset(Long.MAX_VALUE)

    @Synchronized
    private fun reset(startNs: Long) {
        startedAtNs = startNs
        byPress.clear()
        mutableNewestFirst.value = emptyList()
    }

    /** Every file a shot or recording saves, a photo's JPEG first (it opens and decodes faster than a DNG). */
    @Synchronized
    fun add(uri: Uri, pressedAtNs: Long?, jpeg: Boolean) {
        if (pressedAtNs == null || pressedAtNs < startedAtNs) return
        val files = byPress[pressedAtNs].orEmpty()
        byPress[pressedAtNs] = if (jpeg) listOf(uri) + files else files + uri
        mutableNewestFirst.value = byPress.descendingMap().values.flatten()
    }
}
