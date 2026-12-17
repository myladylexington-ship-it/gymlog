package com.gymlog.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Fires when [android.app.AlarmManager] wakes the device at the rest timer's wall-clock end time.
 * Ensures the ongoing countdown notification is removed immediately (never counting into negatives)
 * and the completion alert (sound + vibration) fires even when the app is backgrounded or screen off.
 */
class RestTimerAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val endTimeMs = intent.getLongExtra(EXTRA_END_TIME_MS, 0L)
        val sessionId = if (intent.hasExtra(EXTRA_SESSION_ID)) {
            intent.getLongExtra(EXTRA_SESSION_ID, 0L)
        } else {
            null
        }
        RestTimerService.handleAlarmExpired(context.applicationContext, sessionId, endTimeMs)
    }

    companion object {
        const val EXTRA_SESSION_ID = "alarm_session_id"
        const val EXTRA_END_TIME_MS = "alarm_end_time_ms"
    }
}
