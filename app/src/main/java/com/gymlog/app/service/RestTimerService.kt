package com.gymlog.app.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.CountDownTimer
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.gymlog.app.notification.RestTimerNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TimerState(
    val isRunning: Boolean = false,
    val remainingSeconds: Int = 0,
    val totalSeconds: Int = 0,
    val sessionId: Long? = null,
    val endTimeMs: Long = 0L
)

class RestTimerService : Service() {

    companion object {
        private const val ACTION_START = "com.gymlog.app.action.START_TIMER"
        private const val ACTION_EXTEND = "com.gymlog.app.action.EXTEND_TIMER"
        private const val ACTION_STOP = "com.gymlog.app.action.STOP_TIMER"
        private const val ACTION_COMPLETE = "com.gymlog.app.action.COMPLETE_TIMER"

        private const val EXTRA_DURATION_SECONDS = "duration_seconds"
        private const val EXTRA_ADDITIONAL_SECONDS = "additional_seconds"
        private const val EXTRA_SESSION_ID = "session_id"
        private const val EXTRA_END_TIME_MS = "end_time_ms"
        private const val ALARM_REQUEST_CODE = 1001

        private val completionLock = Any()
        private var lastCompletedEndTimeMs: Long = 0L

        private val _timerState = MutableStateFlow(TimerState())
        val timerState: StateFlow<TimerState> = _timerState.asStateFlow()

        fun start(context: Context, durationSeconds: Int, sessionId: Long? = null) {
            val intent = Intent(context, RestTimerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_DURATION_SECONDS, durationSeconds)
                if (sessionId != null) putExtra(EXTRA_SESSION_ID, sessionId)
            }
            context.startForegroundService(intent)
        }

        fun extend(context: Context, additionalSeconds: Int) {
            val intent = Intent(context, RestTimerService::class.java).apply {
                action = ACTION_EXTEND
                putExtra(EXTRA_ADDITIONAL_SECONDS, additionalSeconds)
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            cancelAlarm(context)
            RestTimerNotification.cancel(context)
            RestTimerNotification.cancelCompleted(context)
            val intent = Intent(context, RestTimerService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
                _timerState.value = TimerState()
            }
        }

        /**
         * Called by [RestTimerAlarmReceiver] when the wall-clock alarm fires.
         * Posts the completion alert and removes the ongoing countdown notification immediately,
         * even if the service's Handler/CountDownTimer was frozen by OS power saving.
         */
        fun handleAlarmExpired(context: Context, sessionId: Long?, expectedEndTimeMs: Long) {
            val current = _timerState.value
            // Ignore stale alarms if the user extended or restarted the timer with a newer endTimeMs.
            if (current.isRunning && current.endTimeMs > expectedEndTimeMs && expectedEndTimeMs > 0L) {
                return
            }
            val effectiveEndTime = if (expectedEndTimeMs > 0L) expectedEndTimeMs else current.endTimeMs
            if (!markCompletedOnce(effectiveEndTime)) return

            _timerState.value = current.copy(
                isRunning = false,
                remainingSeconds = 0
            )
            // Cancel countdown bar immediately so it never ticks into negative values.
            RestTimerNotification.cancel(context)
            // Post sound + vibration completion alert on the dedicated alert channel.
            RestTimerNotification.showCompleted(context, sessionId ?: current.sessionId)

            val completeIntent = Intent(context, RestTimerService::class.java).apply {
                action = ACTION_COMPLETE
                putExtra(EXTRA_END_TIME_MS, effectiveEndTime)
            }
            try {
                context.startService(completeIntent)
            } catch (_: Exception) {
                // Service may already be stopped; notification has already been posted.
            }
        }

        internal fun markCompletedOnce(endTimeMs: Long): Boolean = synchronized(completionLock) {
            if (endTimeMs > 0L && lastCompletedEndTimeMs == endTimeMs) {
                false
            } else {
                lastCompletedEndTimeMs = endTimeMs
                true
            }
        }

        private fun alarmPendingIntent(
            context: Context,
            sessionId: Long?,
            endTimeMs: Long,
            flags: Int = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        ): PendingIntent? {
            val intent = Intent(context, RestTimerAlarmReceiver::class.java).apply {
                putExtra(RestTimerAlarmReceiver.EXTRA_END_TIME_MS, endTimeMs)
                if (sessionId != null) putExtra(RestTimerAlarmReceiver.EXTRA_SESSION_ID, sessionId)
            }
            return PendingIntent.getBroadcast(context, ALARM_REQUEST_CODE, intent, flags)
        }

        private fun scheduleAlarm(context: Context, endTimeMs: Long, sessionId: Long?) {
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = alarmPendingIntent(context, sessionId, endTimeMs) ?: return
            try {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endTimeMs, pi)
                } else {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endTimeMs, pi)
                }
            } catch (_: SecurityException) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endTimeMs, pi)
            }
        }

        private fun cancelAlarm(context: Context) {
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = alarmPendingIntent(
                context,
                sessionId = null,
                endTimeMs = 0L,
                flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            ) ?: return
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    private var countDownTimer: CountDownTimer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var autoDismissRunnable: Runnable? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val duration = intent.getIntExtra(EXTRA_DURATION_SECONDS, 0)
                val sessionId = if (intent.hasExtra(EXTRA_SESSION_ID)) {
                    intent.getLongExtra(EXTRA_SESSION_ID, 0L)
                } else {
                    null
                }
                startTimer(duration, sessionId)
            }
            ACTION_EXTEND -> {
                val additional = intent.getIntExtra(EXTRA_ADDITIONAL_SECONDS, 0)
                extendTimer(additional)
            }
            ACTION_STOP -> {
                stopTimer()
            }
            ACTION_COMPLETE -> {
                finalizeAfterCompletion()
            }
            else -> {
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startTimer(durationSeconds: Int, sessionId: Long?) {
        countDownTimer?.cancel()
        cancelAutoDismiss()
        cancelAlarm(this)

        val endTimeMs = System.currentTimeMillis() + durationSeconds * 1000L

        RestTimerNotification.createChannel(this)
        // Clear any previous "Rest Complete" alert when starting the next rest period.
        RestTimerNotification.cancelCompleted(this)
        val notification = RestTimerNotification.buildNotification(this, endTimeMs, sessionId)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                RestTimerNotification.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(RestTimerNotification.NOTIFICATION_ID, notification)
        }

        _timerState.value = TimerState(
            isRunning = true,
            remainingSeconds = durationSeconds,
            totalSeconds = durationSeconds,
            sessionId = sessionId,
            endTimeMs = endTimeMs
        )

        scheduleAlarm(this, endTimeMs, sessionId)
        startCountDown(endTimeMs, sessionId)
    }

    private fun extendTimer(additionalSeconds: Int) {
        val current = _timerState.value
        if (!current.isRunning) return

        countDownTimer?.cancel()
        cancelAutoDismiss()
        cancelAlarm(this)

        val currentRemaining = ((current.endTimeMs - System.currentTimeMillis() + 500) / 1000)
            .toInt()
            .coerceAtLeast(0)
        val newRemaining = currentRemaining + additionalSeconds
        val newTotal = current.totalSeconds + additionalSeconds
        val endTimeMs = System.currentTimeMillis() + newRemaining * 1000L

        val notification = RestTimerNotification.buildNotification(this, endTimeMs, current.sessionId)
        val manager = getSystemService(android.app.NotificationManager::class.java)
        manager.notify(RestTimerNotification.NOTIFICATION_ID, notification)

        _timerState.value = current.copy(
            remainingSeconds = newRemaining,
            totalSeconds = newTotal,
            endTimeMs = endTimeMs
        )

        scheduleAlarm(this, endTimeMs, current.sessionId)
        startCountDown(endTimeMs, current.sessionId)
    }

    private fun startCountDown(endTimeMs: Long, sessionId: Long?) {
        val durationMs = (endTimeMs - System.currentTimeMillis()).coerceAtLeast(0L)
        if (durationMs == 0L) {
            onTimerReachedEnd(endTimeMs, sessionId)
            return
        }
        countDownTimer = object : CountDownTimer(durationMs, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                val remaining = ((endTimeMs - System.currentTimeMillis() + 500) / 1000)
                    .toInt()
                    .coerceAtLeast(0)
                if (remaining == 0) {
                    cancel()
                    onTimerReachedEnd(endTimeMs, sessionId)
                } else {
                    _timerState.value = _timerState.value.copy(remainingSeconds = remaining)
                }
            }

            override fun onFinish() {
                onTimerReachedEnd(endTimeMs, sessionId)
            }
        }.start()
    }

    private fun onTimerReachedEnd(endTimeMs: Long, sessionId: Long?) {
        cancelAlarm(this)
        if (!markCompletedOnce(endTimeMs)) {
            finalizeAfterCompletion()
            return
        }

        _timerState.value = _timerState.value.copy(
            isRunning = false,
            remainingSeconds = 0
        )

        // Immediately remove the ongoing countdown notification so it never shows negative time,
        // then post the separate alert notification (sound + vibration, stays until dismissed).
        stopForeground(STOP_FOREGROUND_REMOVE)
        RestTimerNotification.cancel(this)
        RestTimerNotification.showCompleted(this, sessionId ?: _timerState.value.sessionId)

        scheduleInAppBarDismiss()
    }

    private fun finalizeAfterCompletion() {
        countDownTimer?.cancel()
        countDownTimer = null
        cancelAlarm(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        RestTimerNotification.cancel(this)
        scheduleInAppBarDismiss()
    }

    private fun scheduleInAppBarDismiss() {
        cancelAutoDismiss()
        autoDismissRunnable = Runnable {
            _timerState.value = TimerState()
            stopSelf()
        }
        handler.postDelayed(autoDismissRunnable!!, 3000L)
    }

    private fun stopTimer() {
        countDownTimer?.cancel()
        countDownTimer = null
        cancelAutoDismiss()
        cancelAlarm(this)
        _timerState.value = TimerState()
        stopForeground(STOP_FOREGROUND_REMOVE)
        RestTimerNotification.cancel(this)
        RestTimerNotification.cancelCompleted(this)
        stopSelf()
    }

    private fun cancelAutoDismiss() {
        autoDismissRunnable?.let { handler.removeCallbacks(it) }
        autoDismissRunnable = null
    }

    override fun onDestroy() {
        countDownTimer?.cancel()
        countDownTimer = null
        cancelAutoDismiss()
        super.onDestroy()
    }
}
