package com.terry.duey.ui

import com.terry.duey.model.AppDate
import com.terry.duey.model.DisplayPolicy
import com.terry.duey.model.TodoItem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardDisplayPolicyTest {
    private val today = AppDate(2026, 5, 25)

    @Test
    fun dashboard_showsDateRangeTodosOnlyWhenTodayIsInRange() {
        assertTrue(
            todo(
                startDate = today,
                endDate = today,
            ).isDisplayedOnDashboard(today),
        )
        assertTrue(
            todo(
                startDate = today.addDays(-1),
                endDate = today.addDays(1),
            ).isDisplayedOnDashboard(today),
        )
        assertFalse(
            todo(
                startDate = today.addDays(1),
                endDate = today.addDays(1),
            ).isDisplayedOnDashboard(today),
        )
        assertFalse(
            todo(
                startDate = today.addDays(-2),
                endDate = today.addDays(-1),
            ).isDisplayedOnDashboard(today),
        )
    }

    @Test
    fun dashboard_showsAlwaysUntilCompleteTodosOnlyBeforeCompletion() {
        assertTrue(
            todo(
                startDate = today.addDays(1),
                endDate = today.addDays(1),
                displayPolicy = DisplayPolicy.ALWAYS_UNTIL_COMPLETE,
            ).isDisplayedOnDashboard(today),
        )
        assertFalse(
            todo(
                startDate = today.addDays(1),
                endDate = today.addDays(1),
                isCompleted = true,
                displayPolicy = DisplayPolicy.ALWAYS_UNTIL_COMPLETE,
            ).isDisplayedOnDashboard(today),
        )
    }

    private fun todo(
        startDate: AppDate,
        endDate: AppDate,
        isCompleted: Boolean = false,
        displayPolicy: DisplayPolicy = DisplayPolicy.DATE_RANGE,
    ): TodoItem = TodoItem(
        title = "Test",
        description = "",
        startDate = startDate,
        endDate = endDate,
        isCompleted = isCompleted,
        displayPolicy = displayPolicy,
    )
}
