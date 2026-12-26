package com.ounben.amaradio.cast

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

internal class CastBackendTest {

    @Test
    fun availableBackends_includesExpectedOptionsPerFlavor() {
        assertEquals(
            listOf(CastBackend.GOOGLE_CAST, CastBackend.FCAST, CastBackend.NONE),
            CastBackend.availableBackends(googleCastSupported = true)
        )
        assertEquals(
            listOf(CastBackend.FCAST, CastBackend.NONE),
            CastBackend.availableBackends(googleCastSupported = false)
        )
    }

    @Test
    fun defaultBackend_preservesExistingBehavior() {
        assertEquals(CastBackend.GOOGLE_CAST, CastBackend.defaultBackend(googleCastSupported = true))
        assertEquals(CastBackend.FCAST, CastBackend.defaultBackend(googleCastSupported = false))
    }

    @Test
    fun resolve_supportsNoneAndFallsBackForUnsupportedOrUnknownValues() {
        assertEquals(CastBackend.NONE, CastBackend.resolve("none", googleCastSupported = true))
        assertEquals(CastBackend.NONE, CastBackend.resolve("none", googleCastSupported = false))

        assertEquals(CastBackend.GOOGLE_CAST, CastBackend.resolve("google_cast", googleCastSupported = true))
        assertEquals(CastBackend.FCAST, CastBackend.resolve("fcast", googleCastSupported = true))
        assertEquals(CastBackend.GOOGLE_CAST, CastBackend.resolve(null, googleCastSupported = true))
        assertEquals(CastBackend.GOOGLE_CAST, CastBackend.resolve("unknown", googleCastSupported = true))

        assertEquals(CastBackend.FCAST, CastBackend.resolve("fcast", googleCastSupported = false))
        assertEquals(CastBackend.FCAST, CastBackend.resolve(null, googleCastSupported = false))
        assertEquals(CastBackend.FCAST, CastBackend.resolve("google_cast", googleCastSupported = false))
        assertEquals(CastBackend.FCAST, CastBackend.resolve("unknown", googleCastSupported = false))
    }
}
