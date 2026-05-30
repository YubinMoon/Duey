package com.terry.duey.notification

import com.terry.duey.model.AppDate
import com.terry.duey.model.ScheduleStatus
import com.terry.duey.model.TodoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DefaultReminderPolicyTest {
    private val today = AppDate(2026, 5, 31)

    @Test
    fun morning_includesTodayStartAndDueWithinThreeDays() {
        val payload = buildPayload(
            DefaultReminderSlot.MORNING_8,
            listOf(
                todo(id = 1, title = "starts today", startDate = today, endDate = today.addDays(10)),
                todo(id = 2, title = "due in three days", startDate = today.addDays(-1), endDate = today.addDays(3)),
                todo(id = 3, title = "due in four days", startDate = today.addDays(1), endDate = today.addDays(4)),
            ),
        )

        assertEquals(listOf("due in three days", "starts today"), payload?.items?.map { it.title })
    }

    @Test
    fun weekAhead_includesExactlySevenDaysLaterStartOrDueOnly() {
        val payload = buildPayload(
            DefaultReminderSlot.WEEK_AHEAD_10,
            listOf(
                todo(id = 1, title = "starts in seven days", startDate = today.addDays(7), endDate = today.addDays(8)),
                todo(id = 2, title = "due in seven days", startDate = today.addDays(1), endDate = today.addDays(7)),
                todo(id = 3, title = "starts in six days", startDate = today.addDays(6), endDate = today.addDays(6)),
                todo(id = 4, title = "due in eight days", startDate = today.addDays(8), endDate = today.addDays(8)),
            ),
        )

        assertEquals(listOf("due in seven days", "starts in seven days"), payload?.items?.map { it.title })
    }

    @Test
    fun afternoon_includesDueWithinThreeDays() {
        val payload = buildPayload(
            DefaultReminderSlot.AFTERNOON_2,
            listOf(
                todo(id = 1, title = "due today", startDate = today.addDays(-1), endDate = today),
                todo(id = 2, title = "due in three days", startDate = today, endDate = today.addDays(3)),
                todo(id = 3, title = "starts today only", startDate = today, endDate = today.addDays(5)),
            ),
        )

        assertEquals(listOf("due today", "due in three days"), payload?.items?.map { it.title })
    }

    @Test
    fun evening_includesTodayDueOnly() {
        val payload = buildPayload(
            DefaultReminderSlot.EVENING_7,
            listOf(
                todo(id = 1, title = "due today", startDate = today.addDays(-1), endDate = today),
                todo(id = 2, title = "due tomorrow", startDate = today, endDate = today.addDays(1)),
            ),
        )

        assertEquals(listOf("due today"), payload?.items?.map { it.title })
    }

    @Test
    fun excludesCompletedDeletedAndInactiveTodos() {
        val payload = buildPayload(
            DefaultReminderSlot.AFTERNOON_2,
            listOf(
                todo(id = 1, title = "completed", endDate = today, isCompleted = true),
                todo(id = 2, title = "deleted", endDate = today, deletedAt = "2026-05-31T00:00:00Z"),
                todo(id = 3, title = "paused", endDate = today, status = ScheduleStatus.PAUSED),
                todo(id = 4, title = "target", endDate = today),
            ),
        )

        assertEquals(listOf("target"), payload?.items?.map { it.title })
    }

    @Test
    fun removesDuplicateWhenOneTodoMatchesStartAndDueConditions() {
        val payload = buildPayload(
            DefaultReminderSlot.MORNING_8,
            listOf(
                todo(id = 1, title = "starts and ends today", startDate = today, endDate = today),
            ),
        )

        assertEquals(listOf("starts and ends today"), payload?.items?.map { it.title })
    }

    @Test
    fun returnsNullWhenThereAreNoTargets() {
        val payload = buildPayload(
            DefaultReminderSlot.EVENING_7,
            listOf(
                todo(id = 1, title = "due tomorrow", startDate = today, endDate = today.addDays(1)),
            ),
        )

        assertNull(payload)
    }

    private fun buildPayload(
        slot: DefaultReminderSlot,
        todos: List<TodoItem>,
    ): DefaultReminderPayload? = DefaultReminderPolicy.buildPayload(slot, today, todos)

    private fun todo(
        id: Long,
        title: String,
        startDate: AppDate = today,
        endDate: AppDate = today,
        isCompleted: Boolean = false,
        deletedAt: String? = null,
        status: ScheduleStatus = ScheduleStatus.ACTIVE,
    ): TodoItem = TodoItem(
        id = id,
        title = title,
        description = "",
        startDate = startDate,
        endDate = endDate,
        isCompleted = isCompleted,
        status = status,
        deletedAt = deletedAt,
    )
}
