package com.terry.duey.ai;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.terry.duey.sync.SyncPayload;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

class ScheduleAiPromptFactoryTest {
    @Test
    void create_includesCurrentTimeCategoriesTodosAndRecurringTemplates() {
        ScheduleAiPromptFactory factory =
                new ScheduleAiPromptFactory(
                        Clock.fixed(
                                Instant.parse("2026-05-09T01:02:03Z"), ZoneId.of("Asia/Seoul")));
        SyncPayload userData =
                new SyncPayload(
                        List.of(
                                new SyncPayload.CategoryPayload(
                                        "category-1",
                                        "학교",
                                        1,
                                        "2026-05-01T00:00:00Z",
                                        "2026-05-01T00:00:00Z",
                                        null)),
                        List.of(
                                new SyncPayload.TodoPayload(
                                        "todo-1",
                                        "수학 과제",
                                        "",
                                        "category-1",
                                        "2026-05-10",
                                        "2026-05-10",
                                        false,
                                        null,
                                        null,
                                        "PERIODIC_TASK",
                                        "ACTIVE",
                                        "NORMAL",
                                        null,
                                        null,
                                        null,
                                        "CHECK",
                                        "2026-05-01T00:00:00Z",
                                        "2026-05-01T00:00:00Z",
                                        null)),
                        List.of(
                                new SyncPayload.RecurringTemplatePayload(
                                        "template-1",
                                        "영어 단어",
                                        "",
                                        "category-1",
                                        "2026-05-01",
                                        "2026-06-01",
                                        "DAILY",
                                        "",
                                        0,
                                        1,
                                        null,
                                        "2026-05-01T00:00:00Z",
                                        "2026-05-01T00:00:00Z",
                                        null)));

        ScheduleAiPrompt prompt = factory.create(userData);

        assertTrue(prompt.systemPrompt().contains("Korean voice input"));
        assertTrue(prompt.userPrompt().contains("현재 시간: 2026-05-09T10:02:03+09:00"));
        assertTrue(prompt.userPrompt().contains("사용 가능한 카테고리"));
        assertTrue(prompt.userPrompt().contains("학교"));
        assertTrue(prompt.userPrompt().contains("수학 과제"));
        assertTrue(prompt.userPrompt().contains("영어 단어"));
    }
}
