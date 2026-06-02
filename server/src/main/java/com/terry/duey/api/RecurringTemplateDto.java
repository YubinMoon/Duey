package com.terry.duey.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class RecurringTemplateDto {
    private RecurringTemplateDto() {}

    public record RecurringTemplateResponse(
            String id,
            String title,
            String description,
            String categoryId,
            String repeatStartDate,
            String repeatEndDate,
            String repeatType,
            List<String> weeklyDays,
            int monthlyDay,
            int periodLengthDays,
            String lastGeneratedUntil,
            String createdAt,
            String updatedAt,
            String deletedAt) {}

    public record CreateRecurringTemplateRequest(
            @NotBlank @Size(max = 240) String title,
            @Size(max = 4000) String description,
            String categoryId,
            @NotNull String repeatStartDate,
            @NotNull String repeatEndDate,
            @NotBlank String repeatType,
            List<String> weeklyDays,
            Integer monthlyDay,
            Integer periodLengthDays) {}

    public record UpdateRecurringTemplateRequest(
            @Size(max = 240) String title,
            @Size(max = 4000) String description,
            String categoryId,
            String repeatStartDate,
            String repeatEndDate,
            String repeatType,
            List<String> weeklyDays,
            Integer monthlyDay,
            Integer periodLengthDays) {}
}
