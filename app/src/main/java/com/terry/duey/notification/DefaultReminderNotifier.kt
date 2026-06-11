package com.terry.duey.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.terry.duey.MainActivity
import com.terry.duey.R

object DefaultReminderNotifier {
    private const val CHANNEL_ID = "default_schedule_reminders"
    private const val CHANNEL_NAME = "\uC77C\uC815 \uC54C\uB9BC"

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "\uAE30\uBCF8 \uC77C\uC815 \uC54C\uB9BC"
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun canNotify(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

    fun show(
        context: Context,
        payload: DefaultReminderPayload,
    ) {
        if (!canNotify(context)) return

        createChannel(context)

        val launchIntent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context,
            payload.slot.ordinal,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val lines = payload.items.map { item ->
            "${item.title} (${item.startDate}~${item.endDate})"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(payload.title)
            .setContentText(lines.firstOrNull().orEmpty())
            .setStyle(
                NotificationCompat.InboxStyle().also { style ->
                    lines.take(6).forEach(style::addLine)
                    if (lines.size > 6) {
                        style.setSummaryText("\uC678 ${lines.size - 6}\uAC1C")
                    }
                },
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(payload.slot.notificationId(), notification)
        } catch (_: SecurityException) {
            return
        }
    }

    private fun DefaultReminderSlot.notificationId(): Int = when (this) {
        DefaultReminderSlot.MORNING_8 -> 800
        DefaultReminderSlot.WEEK_AHEAD_10 -> 1000
        DefaultReminderSlot.AFTERNOON_2 -> 1400
        DefaultReminderSlot.EVENING_7 -> 1900
    }
}
