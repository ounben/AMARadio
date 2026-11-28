package com.ounben.amaradio.cast

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Dummy CastManager for FOSS flavor.
 * Google Cast is not available in the FOSS version.
 */
class CastManager private constructor(context: Context) {
    val castPlayer: Any? = null
    private val _isCasting = MutableStateFlow(false)
    val isCasting: StateFlow<Boolean> = _isCasting

    fun ensureInitializedAsync(context: Context, onInitialized: ((Any) -> Unit)? = null) {}
    fun stopAndDisconnectCastSession(stopCasting: Boolean = true) {}

    companion object {
        const val isGoogleCastSupported: Boolean = false
        fun init(context: Context): CastManager = CastManager(context)
        fun getInstance(context: Context? = null): CastManager? = null
    }
}
