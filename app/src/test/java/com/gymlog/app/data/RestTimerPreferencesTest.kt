package com.gymlog.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RestTimerPreferencesTest {

    @Test
    fun `resolveRestSeconds uses per-exercise override when positive`() {
        assertEquals(150, resolveRestSeconds(exerciseRestSeconds = 150, defaultRestSeconds = 90))
    }

    @Test
    fun `resolveRestSeconds falls back to default when null or non-positive`() {
        assertEquals(90, resolveRestSeconds(exerciseRestSeconds = null, defaultRestSeconds = 90))
        assertEquals(120, resolveRestSeconds(exerciseRestSeconds = 0, defaultRestSeconds = 120))
        assertEquals(60, resolveRestSeconds(exerciseRestSeconds = -10, defaultRestSeconds = 60))
    }

    @Test
    fun `sanitizeRestSeconds clamps to valid bounds`() {
        assertEquals(RestTimerPreferences.MIN_REST_SECONDS, sanitizeRestSeconds(1))
        assertEquals(RestTimerPreferences.MAX_REST_SECONDS, sanitizeRestSeconds(99999))
        assertEquals(75, sanitizeRestSeconds(75))
    }
}
