package com.ounben.amaradio.cast

import android.content.Context
import androidx.preference.PreferenceManager

enum class CastBackend(val prefValue: String) {
    GOOGLE_CAST("google_cast"),
    FCAST("fcast"),
    UPNP("upnp"),
    NONE("none");

    companion object {
        const val PREF_KEY = "settings_cast_backend"

        fun availableBackends(googleCastSupported: Boolean): List<CastBackend> {
            return if (googleCastSupported) {
                listOf(GOOGLE_CAST, FCAST, NONE)
            } else {
                listOf(FCAST, NONE)
            }
        }

        fun defaultBackend(googleCastSupported: Boolean): CastBackend {
            return if (googleCastSupported) GOOGLE_CAST else FCAST
        }

        fun resolve(prefValue: String?, googleCastSupported: Boolean): CastBackend {
            val parsed = entries.firstOrNull { it.prefValue == prefValue }
            val available = availableBackends(googleCastSupported)
            return if (parsed != null && parsed in available) {
                parsed
            } else {
                defaultBackend(googleCastSupported)
            }
        }

        fun resolve(context: Context, googleCastSupported: Boolean): CastBackend {
            val prefValue = try {
                val appContext = context.applicationContext ?: context
                PreferenceManager.getDefaultSharedPreferences(appContext).getString(PREF_KEY, null)
            } catch (_: Throwable) {
                null
            }
            return resolve(prefValue, googleCastSupported)
        }
    }
}
