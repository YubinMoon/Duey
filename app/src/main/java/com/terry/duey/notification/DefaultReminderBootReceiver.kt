package com.terry.duey.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class DefaultReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> DefaultReminderScheduler.schedule(context)

            DefaultReminderScheduler.ACTION_RUN_DEFAULT_REMINDER -> {
                val slotName = intent.getStringExtra(DefaultReminderScheduler.EXTRA_SLOT) ?: return
                val slot = DefaultReminderSlot.entries.firstOrNull { it.name == slotName } ?: return
                DefaultReminderScheduler.enqueueWorker(context, slot)
                DefaultReminderScheduler.scheduleNext(context, slot)
            }
        }
    }
}
