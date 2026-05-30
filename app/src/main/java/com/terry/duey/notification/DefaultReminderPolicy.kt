package com.terry.duey.notification

import com.terry.duey.model.AppDate
import com.terry.duey.model.ScheduleStatus
import com.terry.duey.model.TodoItem

enum class DefaultReminderSlot(
    val hour: Int,
    val minute: Int = 0,
) {
    MORNING_8(8),
    WEEK_AHEAD_10(10),
    AFTERNOON_2(14),
    EVENING_7(19),
}

data class DefaultReminderPayload(
    val slot: DefaultReminderSlot,
    val title: String,
    val items: List<TodoItem>,
)

object DefaultReminderPolicy {
    fun buildPayload(
        slot: DefaultReminderSlot,
        today: AppDate,
        todos: List<TodoItem>,
    ): DefaultReminderPayload? {
        val items = todos
            .asSequence()
            .filter { it.isReminderEligible() }
            .filter { todo -> todo.matches(slot, today) }
            .distinctBy { it.reminderIdentity() }
            .sortedWith(compareBy<TodoItem>({ it.endDate }, { it.startDate }, { it.title }, { it.id }))
            .toList()

        if (items.isEmpty()) return null

        return DefaultReminderPayload(
            slot = slot,
            title = titleFor(slot, items.size),
            items = items,
        )
    }

    private fun TodoItem.isReminderEligible(): Boolean = !isCompleted && deletedAt == null && status == ScheduleStatus.ACTIVE

    private fun TodoItem.matches(
        slot: DefaultReminderSlot,
        today: AppDate,
    ): Boolean = when (slot) {
        DefaultReminderSlot.MORNING_8 ->
            startDate == today || endDate in today..today.addDays(3)
        DefaultReminderSlot.WEEK_AHEAD_10 -> {
            val target = today.addDays(7)
            startDate == target || endDate == target
        }
        DefaultReminderSlot.AFTERNOON_2 ->
            endDate in today..today.addDays(3)
        DefaultReminderSlot.EVENING_7 ->
            endDate == today
    }

    private fun TodoItem.reminderIdentity(): String = if (id != 0L) {
        "local:$id"
    } else {
        "remote:$remoteId"
    }

    private fun titleFor(slot: DefaultReminderSlot, count: Int): String = when (slot) {
        DefaultReminderSlot.MORNING_8 -> "\uC624\uB298 \uD655\uC778\uD560 \uC77C\uC815 ${count}\uAC1C"
        DefaultReminderSlot.WEEK_AHEAD_10 -> "7\uC77C \uB4A4 \uC77C\uC815 ${count}\uAC1C"
        DefaultReminderSlot.AFTERNOON_2 -> "\uB9C8\uAC10 \uC784\uBC15 \uC77C\uC815 ${count}\uAC1C"
        DefaultReminderSlot.EVENING_7 -> "\uC624\uB298 \uB9C8\uAC10 \uC77C\uC815 ${count}\uAC1C"
    }
}
