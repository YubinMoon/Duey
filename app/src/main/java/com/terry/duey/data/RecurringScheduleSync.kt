package com.terry.duey.data

import androidx.room.withTransaction
import com.terry.duey.model.AppDate
import com.terry.duey.model.RecurringTemplate
import com.terry.duey.model.TodoItem
import java.time.Instant

suspend fun syncRecurringSchedules(
    database: AppDatabase,
    today: AppDate = AppDate.today(),
) {
    val targetUntil = today.addDays(RECURRING_GENERATION_DAYS)
    val templates = database.recurringTemplateDao().getTemplatesSnapshot()

    database.withTransaction {
        templates.forEach { template ->
            syncRecurringTemplate(database, template, today, targetUntil)
        }
    }
}

suspend fun syncRecurringTemplate(
    database: AppDatabase,
    template: RecurringTemplate,
    today: AppDate = AppDate.today(),
    targetUntil: AppDate = today.addDays(RECURRING_GENERATION_DAYS),
) {
    val generationStart = template.nextGenerationStart(today)
    val generatedTodos = RecurringScheduleGenerator.generatedTodos(
        template = template,
        fromDate = generationStart,
        untilDate = targetUntil,
    ).map { todo ->
        val now = Instant.now().toString()
        todo.copy(createdAt = now, updatedAt = now, syncDirty = true)
    }
    val lastGeneratedDate = lastGeneratedOccurrenceDate(generatedTodos)
    if (lastGeneratedDate != null) {
        database.todoDao().insertTodos(generatedTodos)
        database.recurringTemplateDao().updateLastGeneratedUntil(template.id, lastGeneratedDate, Instant.now().toString())
    }
}

internal fun lastGeneratedOccurrenceDate(generatedTodos: List<TodoItem>): AppDate? = generatedTodos
    .map { todo -> todo.recurringOccurrenceDate ?: todo.startDate }
    .maxOrNull()
