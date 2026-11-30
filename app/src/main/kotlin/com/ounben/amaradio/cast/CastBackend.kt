package com.ounben.amaradio.cast

enum class CastBackend(val prefValue: String) {
    GOOGLE_CAST("google_cast"),
    FCAST("fcast"),
    UPNP("upnp");

    companion object {
        const val PREF_KEY = "settings_cast_backend"

        fun availableBackends(googleCastSupported: Boolean): List<CastBackend> {
            return if (googleCastSupported) {
                listOf(GOOGLE_CAST)
            } else {
                listOf(FCAST)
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
    }
}
