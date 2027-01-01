package com.rawr.camera

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner

/**
 * One [CaptureViewModel] per process, for every viewfinder activity: a second camera engine would fight the first
 * (the lock screen camera has its own task). Never cleared, as a cleared engine lives on until its saves finish and
 * the next viewfinder could open before that: the engine goes with the process.
 */
internal object CaptureSession : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()

    fun viewModel(application: Application): CaptureViewModel = ViewModelProvider(
        this, ViewModelProvider.AndroidViewModelFactory.getInstance(application)
    )[CaptureViewModel::class.java]
}
