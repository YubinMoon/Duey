package com.terry.duey.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class TodoDto {
    private TodoDto() {}

    public record TodoResponse(
            String id,
            String title,
            String description,
            String categoryId,
            String startDate,
            String endDate,
            boolean completed,
            String recurringTemplateId,
            String recurringOccurrenceDate,
            String displayPolicy,
            String status,
            String priority,
            String originalText,
            String recurrenceRule,
            String reminderRule,
            String completionMode,
            String createdAt,
            String updatedAt,
            String deletedAt) {}

    public record CreateTodoRequest(
            @NotBlank @Size(max = 240) String title,
            @Size(max = 4000) String description,
            String categoryId,
            @NotNull String startDate,
            String endDate,
            Boolean completed,
            String recurringTemplateId,
            String recurringOccurrenceDate,
            String displayPolicy,
            String status,
            String priority,
            String originalText,
            String recurrenceRule,
            String reminderRule,
            String completionMode) {}

    public record UpdateTodoRequest(
            @Size(max = 240) String title,
            @Size(max = 4000) String description,
            String categoryId,
            String startDate,
            String endDate,
            Boolean completed,
            String recurringTemplateId,
            String recurringOccurrenceDate,
            String displayPolicy,
            String status,
            String priority,
            String originalText,
            String recurrenceRule,
            String reminderRule,
            String completionMode) {}
}
