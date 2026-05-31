package com.terry.duey.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object DefaultReminderScheduler {
    const val ACTION_RUN_DEFAULT_REMINDER = "com.terry.duey.notification.RUN_DEFAULT_REMINDER"
    const val EXTRA_SLOT = "slot"

    fun schedule(context: Context) {
        DefaultReminderNotifier.createChannel(context)
        cancelLegacyPeriodicWork(context)

        DefaultReminderSlot.entries.forEach { slot ->
            scheduleNext(context, slot)
        }
    }

    fun scheduleNext(
        context: Context,
        slot: DefaultReminderSlot,
    ) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val triggerAtMillis = nextTriggerAtMillis(slot)
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAtMillis,
            pendingIntent(context, slot),
        )
    }

    fun enqueueWorker(
        context: Context,
        slot: DefaultReminderSlot,
    ) {
        val request = OneTimeWorkRequestBuilder<DefaultReminderWorker>()
            .setInputData(
                Data.Builder()
                    .putString(DefaultReminderWorker.KEY_SLOT, slot.name)
                    .build(),
            )
            .build()

        WorkManager.getInstance(context.applicationContext).enqueue(request)
    }

    private fun cancelLegacyPeriodicWork(context: Context) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        DefaultReminderSlot.entries.forEach { slot ->
            workManager.cancelUniqueWork("default_reminder_${slot.name}")
        }
    }

    private fun nextTriggerAtMillis(slot: DefaultReminderSlot): Long {
        val now = LocalDateTime.now()
        var target = now.toLocalDate().atTime(LocalTime.of(slot.hour, slot.minute))
        if (!target.isAfter(now)) {
            target = target.plusDays(1)
        }
        return target.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private fun pendingIntent(
        context: Context,
        slot: DefaultReminderSlot,
    ): PendingIntent {
        val intent = Intent(context, DefaultReminderAlarmReceiver::class.java)
            .setAction(ACTION_RUN_DEFAULT_REMINDER)
            .putExtra(EXTRA_SLOT, slot.name)
        return PendingIntent.getBroadcast(
            context,
            slot.ordinal,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
