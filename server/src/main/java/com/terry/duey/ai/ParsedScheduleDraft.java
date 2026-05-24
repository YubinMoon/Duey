package com.terry.duey.ai;

public record ParsedScheduleDraft(
        String title,
        String description,
        String category,
        String startDate,
        String endDate,
        String displayPolicy,
        String status,
        String priority,
        String completionMode,
        String originalText,
        String recurrenceRule,
        String reminderRule) {}
