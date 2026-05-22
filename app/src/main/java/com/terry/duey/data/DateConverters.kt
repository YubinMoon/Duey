package com.terry.duey.data

import androidx.room.TypeConverter
import com.terry.duey.model.AppDate
import com.terry.duey.model.CompletionMode
import com.terry.duey.model.DisplayPolicy
import com.terry.duey.model.Priority
import com.terry.duey.model.RecurrenceRule
import com.terry.duey.model.ReminderRule
import com.terry.duey.model.ScheduleStatus
import com.terry.duey.model.ScheduleType

class DateConverters {
    @TypeConverter
    fun fromAppDate(date: AppDate): String = date.toStorageString()

    @TypeConverter
    fun toAppDate(value: String): AppDate = AppDate.fromStorageString(value)

    @TypeConverter
    fun fromScheduleType(value: ScheduleType): String = value.name

    @TypeConverter
    fun toScheduleType(value: String): ScheduleType = ScheduleType.entries.firstOrNull { it.name == value } ?: ScheduleType.PERIODIC_TASK

    @TypeConverter
    fun fromDisplayPolicy(value: DisplayPolicy): String = value.name

    @TypeConverter
    fun toDisplayPolicy(value: String): DisplayPolicy =
        DisplayPolicy.entries.firstOrNull { it.name == value } ?: DisplayPolicy.RANGE_ON_CALENDAR

    @TypeConverter
    fun fromScheduleStatus(value: ScheduleStatus): String = value.name

    @TypeConverter
    fun toScheduleStatus(value: String): ScheduleStatus = ScheduleStatus.entries.firstOrNull { it.name == value } ?: ScheduleStatus.ACTIVE

    @TypeConverter
    fun fromPriority(value: Priority): String = value.name

    @TypeConverter
    fun toPriority(value: String): Priority = Priority.entries.firstOrNull { it.name == value } ?: Priority.NORMAL

    @TypeConverter
    fun fromCompletionMode(value: CompletionMode): String = value.name

    @TypeConverter
    fun toCompletionMode(value: String): CompletionMode = CompletionMode.entries.firstOrNull { it.name == value } ?: CompletionMode.CHECK

    @TypeConverter
    fun fromRecurrenceRule(value: RecurrenceRule?): String? = value?.expression

    @TypeConverter
    fun toRecurrenceRule(value: String?): RecurrenceRule? = value?.takeIf(String::isNotBlank)?.let(::RecurrenceRule)

    @TypeConverter
    fun fromReminderRule(value: ReminderRule?): String? = value?.expression

    @TypeConverter
    fun toReminderRule(value: String?): ReminderRule? = value?.takeIf(String::isNotBlank)?.let(::ReminderRule)
}
