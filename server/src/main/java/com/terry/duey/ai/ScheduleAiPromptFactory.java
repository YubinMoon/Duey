package com.terry.duey.ai;

import com.terry.duey.sync.SyncPayload;
import java.time.Clock;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class ScheduleAiPromptFactory {
    private static final int MAX_TODOS = 20;
    private static final int MAX_RECURRING_TEMPLATES = 10;
    private static final String SYSTEM_PROMPT =
            """
            You extract schedule drafts from Korean voice input for a todo and schedule app.
            Return only JSON that matches the requested schema.
            Use the user's existing categories when one clearly matches.
            Infer dates from the current time and context. If the end date is unclear, use the start date.
            Do not invent details that are not supported by the voice input or context.
            """;

    private final Clock clock;

    public ScheduleAiPromptFactory() {
        this(Clock.systemDefaultZone());
    }

    ScheduleAiPromptFactory(Clock clock) {
        this.clock = clock;
    }

    public ScheduleAiPrompt create(SyncPayload userData) {
        ZonedDateTime now = ZonedDateTime.now(clock);
        return new ScheduleAiPrompt(
                SYSTEM_PROMPT.trim(),
                """
                현재 시간: %s
                시간대: %s

                사용 가능한 카테고리:
                %s

                유저의 다른 일정:
                %s

                유저의 반복 일정:
                %s

                요청:
                첨부된 음성에서 일정 초안을 추출하세요. 카테고리는 위 목록 중 가장 적절한 이름을 사용하세요.
                """
                        .formatted(
                                DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(now),
                                now.getZone(),
                                categories(userData),
                                todos(userData),
                                recurringTemplates(userData))
                        .trim());
    }

    private String categories(SyncPayload userData) {
        String text =
                userData.categories().stream()
                        .filter(category -> category.deletedAt() == null)
                        .sorted(Comparator.comparingInt(SyncPayload.CategoryPayload::sortOrder))
                        .map(category -> "- " + category.name())
                        .collect(Collectors.joining("\n"));
        return emptyFallback(text);
    }

    private String todos(SyncPayload userData) {
        Map<String, String> categoryNames =
                userData.categories().stream()
                        .collect(
                                Collectors.toMap(
                                        SyncPayload.CategoryPayload::id,
                                        SyncPayload.CategoryPayload::name,
                                        (left, right) -> left));
        String text =
                userData.todos().stream()
                        .filter(todo -> todo.deletedAt() == null)
                        .sorted(
                                Comparator.comparing(
                                                SyncPayload.TodoPayload::startDate,
                                                Comparator.nullsLast(String::compareTo))
                                        .thenComparing(SyncPayload.TodoPayload::title))
                        .limit(MAX_TODOS)
                        .map(todo -> todoLine(todo, categoryNames))
                        .collect(Collectors.joining("\n"));
        return emptyFallback(text);
    }

    private String todoLine(SyncPayload.TodoPayload todo, Map<String, String> categoryNames) {
        String category = categoryNames.getOrDefault(todo.categoryId(), "");
        String status = todo.completed() ? "완료" : "미완료";
        return "- %s (%s ~ %s, %s%s)"
                .formatted(
                        todo.title(),
                        todo.startDate(),
                        todo.endDate(),
                        status,
                        category.isBlank() ? "" : ", " + category);
    }

    private String recurringTemplates(SyncPayload userData) {
        Map<String, String> categoryNames =
                userData.categories().stream()
                        .collect(
                                Collectors.toMap(
                                        SyncPayload.CategoryPayload::id,
                                        SyncPayload.CategoryPayload::name,
                                        (left, right) -> left));
        String text =
                userData.recurringTemplates().stream()
                        .filter(template -> template.deletedAt() == null)
                        .sorted(
                                Comparator.comparing(
                                                SyncPayload.RecurringTemplatePayload
                                                        ::repeatStartDate,
                                                Comparator.nullsLast(String::compareTo))
                                        .thenComparing(SyncPayload.RecurringTemplatePayload::title))
                        .limit(MAX_RECURRING_TEMPLATES)
                        .map(template -> recurringTemplateLine(template, categoryNames))
                        .collect(Collectors.joining("\n"));
        return emptyFallback(text);
    }

    private String recurringTemplateLine(
            SyncPayload.RecurringTemplatePayload template, Map<String, String> categoryNames) {
        String category = categoryNames.getOrDefault(template.categoryId(), "");
        return "- %s (%s, %s ~ %s%s)"
                .formatted(
                        template.title(),
                        template.repeatType(),
                        template.repeatStartDate(),
                        template.repeatEndDate(),
                        category.isBlank() ? "" : ", " + category);
    }

    private String emptyFallback(String text) {
        return text.isBlank() ? "- 없음" : text;
    }
}
