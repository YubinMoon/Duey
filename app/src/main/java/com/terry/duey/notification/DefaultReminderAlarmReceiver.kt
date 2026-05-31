package com.terry.duey.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class DefaultReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != DefaultReminderScheduler.ACTION_RUN_DEFAULT_REMINDER) return

        val slotName = intent.getStringExtra(DefaultReminderScheduler.EXTRA_SLOT) ?: return
        val slot = DefaultReminderSlot.entries.firstOrNull { it.name == slotName } ?: return
        DefaultReminderScheduler.enqueueWorker(context, slot)
        DefaultReminderScheduler.scheduleNext(context, slot)
    }
}
