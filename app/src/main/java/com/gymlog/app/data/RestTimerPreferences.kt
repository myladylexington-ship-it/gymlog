package com.gymlog.app.data

import android.content.Context

object RestTimerPreferences {
    private const val PREFS_NAME = "gymlog_prefs"
    private const val KEY_DEFAULT_REST_SECONDS = "default_rest_seconds"

    const val DEFAULT_REST_SECONDS = 90
    const val MIN_REST_SECONDS = 5
    const val MAX_REST_SECONDS = 3600

    fun getDefaultRestSeconds(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getInt(KEY_DEFAULT_REST_SECONDS, DEFAULT_REST_SECONDS)
        return sanitizeRestSeconds(saved)
    }

    fun setDefaultRestSeconds(context: Context, seconds: Int) {
        val clean = sanitizeRestSeconds(seconds)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_DEFAULT_REST_SECONDS, clean)
            .apply()
    }
}

fun sanitizeRestSeconds(seconds: Int): Int =
    seconds.coerceIn(RestTimerPreferences.MIN_REST_SECONDS, RestTimerPreferences.MAX_REST_SECONDS)

fun resolveRestSeconds(exerciseRestSeconds: Int?, defaultRestSeconds: Int): Int =
    exerciseRestSeconds?.takeIf { it > 0 }?.let(::sanitizeRestSeconds)
        ?: sanitizeRestSeconds(defaultRestSeconds)
