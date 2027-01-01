package com.rawr.camera

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.PowerManager
import com.rawr.camera.model.CaptureMode
import java.lang.ref.WeakReference

/**
 * Rawr as the lock screen camera (STILL_IMAGE_CAMERA_SECURE): the viewfinder over the keyguard, in its own task and
 * sharing the camera with [MainActivity]. Over the keyguard it shows only the shots of its own session, and everything
 * else that leaves the viewfinder asks to unlock first. A session ends when the screen goes off or the camera is
 * launched again. Left with the phone unlocked, it closes: normal Rawr takes over, with the same camera.
 */
class SecureCameraActivity : MainActivity() {
    override val lockScreenCamera = true

    // As other lock screen cameras do: the next wake shows the lock screen, not the camera.
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Delivered late while another app covers the camera, possibly after it was launched again.
            // With the task, so that a gallery opened from the camera does not stay under the next session.
            if (!getSystemService(PowerManager::class.java).isInteractive) finishAndRemoveTask()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Any app can start this over the lock screen: the developer extras MainActivity reads are dropped.
        intent.replaceExtras(null as Bundle?)
        if (savedInstanceState == null) CameraIntentRequest.mode = CaptureMode.Photo
        super.onCreate(savedInstanceState)
        // A recreation (theme, display) carries the session on; after a process death there is none to carry on.
        if (savedInstanceState == null || !lockScreenShots.inSession) lockScreenShots.startSession()
        live = WeakReference(this)
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        CameraIntentRequest.mode = CaptureMode.Photo
        lockScreenShots.startSession()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !isLocked()) finishAndRemoveTask()
    }

    override fun onDestroy() {
        unregisterReceiver(screenOff)
        // Not when a newer instance was created before this one was destroyed.
        if (isFinishing && live.get() === this) lockScreenShots.endSession()
        super.onDestroy()
    }

    companion object {
        private var live = WeakReference<SecureCameraActivity>(null)

        /** A lock screen camera left hidden in its own task would stop a swipe from Recents closing Rawr's process. */
        fun closeLeftover() {
            live.get()?.takeUnless { it.isLocked() }?.finishAndRemoveTask()
        }
    }
}
