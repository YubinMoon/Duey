package com.terry.duey.notification

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.terry.duey.data.AppDatabase
import com.terry.duey.model.AppDate

class DefaultReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val slotName = inputData.getString(KEY_SLOT) ?: return Result.success()
        val slot = DefaultReminderSlot.entries.firstOrNull { it.name == slotName } ?: return Result.success()
        val todos = AppDatabase.getDatabase(applicationContext).todoDao().getAllTodosSnapshot()
        val payload = DefaultReminderPolicy.buildPayload(
            slot = slot,
            today = AppDate.today(),
            todos = todos,
        ) ?: return Result.success()

        DefaultReminderNotifier.show(applicationContext, payload)
        return Result.success()
    }

    companion object {
        const val KEY_SLOT = "slot"
    }
}
