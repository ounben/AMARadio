package com.ounben.amaradio

import android.content.Intent
import android.util.Log
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object AppEventManager {
    private const val TAG = "AppEventManager"

    private val _events = MutableSharedFlow<Intent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val events = _events.asSharedFlow()

    fun sendEvent(event: Intent) {
        try {
            if (!_events.tryEmit(event)) {
                Log.w(TAG, "Failed to emit event: ${event.action}")
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Error emitting event: ${event.action}", t)
        }
    }
}
