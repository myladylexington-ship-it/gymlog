package com.gymlog.app.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import com.gymlog.app.MainActivity
import com.gymlog.app.R

object RestTimerNotification {

    const val CHANNEL_ID = "rest_timer"
    const val COMPLETE_CHANNEL_ID = "rest_timer_complete"
    const val NOTIFICATION_ID = 1
    const val COMPLETE_NOTIFICATION_ID = 2
    const val EXTRA_SESSION_ID = "rest_timer_session_id"

    private val COMPLETE_VIBRATION_PATTERN = longArrayOf(0, 300, 200, 300)

    fun createChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        // Do NOT delete the channel here. deleteNotificationChannel throws
        // SecurityException ("Not allowed to delete channel ... with a foreground
        // service") whenever the rest-timer foreground service is using it, which
        // crashed the app when finishing a set (or relaunching) mid-timer (#28).
        // createNotificationChannel is a no-op when the channel already exists, so
        // it is safe to call on every launch and every timer start.
        val ongoingChannel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_description)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(ongoingChannel)

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val completeChannel = NotificationChannel(
            COMPLETE_CHANNEL_ID,
            context.getString(R.string.notification_complete_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_complete_channel_description)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            setSound(soundUri, audioAttributes)
            enableVibration(true)
            vibrationPattern = COMPLETE_VIBRATION_PATTERN
        }
        manager.createNotificationChannel(completeChannel)
    }

    fun buildNotification(context: Context, endTimeMs: Long, sessionId: Long? = null): Notification {
        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (sessionId != null) putExtra(EXTRA_SESSION_ID, sessionId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.notification_timer_title))
            .setContentText(context.getString(R.string.notification_timer_text))
            .setWhen(endTimeMs)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setRequestPromotedOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    fun buildCompletedNotification(context: Context, sessionId: Long? = null): Notification {
        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (sessionId != null) putExtra(EXTRA_SESSION_ID, sessionId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            1,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, COMPLETE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.notification_timer_complete_title))
            .setContentText(context.getString(R.string.notification_timer_complete_text))
            .setOngoing(false)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_VIBRATE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)
            .build()
    }

    fun show(context: Context, endTimeMs: Long, sessionId: Long? = null) {
        val notification = buildNotification(context, endTimeMs, sessionId)
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)
    }

    fun showCompleted(context: Context, sessionId: Long? = null) {
        createChannel(context)
        val notification = buildCompletedNotification(context, sessionId)
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.notify(COMPLETE_NOTIFICATION_ID, notification)
    }

    fun cancel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.cancel(NOTIFICATION_ID)
    }

    fun cancelCompleted(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.cancel(COMPLETE_NOTIFICATION_ID)
    }
}
