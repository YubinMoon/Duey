package com.terry.duey.ai;

import com.google.genai.Client;
import com.google.genai.types.Content;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.Part;
import com.google.genai.types.Schema;
import com.google.genai.types.ThinkingConfig;
import com.google.genai.types.Type.Known;
import com.terry.duey.config.DueyProperties;
import com.terry.duey.sync.SyncPayload;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Component
public class GeminiScheduleAiProvider implements ScheduleAiProvider {
    private final DueyProperties properties;
    private final JsonMapper jsonMapper;
    private final ScheduleAiPromptFactory promptFactory;

    public GeminiScheduleAiProvider(
            DueyProperties properties,
            JsonMapper jsonMapper,
            ScheduleAiPromptFactory promptFactory) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.promptFactory = promptFactory;
    }

    @Override
    public ParsedScheduleDraft parseAudio(
            byte[] audioBytes, String mimeType, SyncPayload userData) {
        if (audioBytes.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Audio file is empty");
        }
        if (!"gemini".equalsIgnoreCase(properties.ai().provider())) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "AI provider is not configured");
        }
        if (properties.ai().geminiApiKey() == null || properties.ai().geminiApiKey().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Gemini API key is not configured");
        }

        ScheduleAiPrompt prompt = promptFactory.create(userData);
        GenerateContentResponse response;
        long startedAt = System.nanoTime();
        try (Client client = Client.builder().apiKey(properties.ai().geminiApiKey()).build()) {
            response =
                    client.models.generateContent(
                            properties.ai().geminiModel(),
                            geminiContent(prompt, audioBytes, mimeType),
                            geminiConfig(prompt));
        } finally {
            long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000;
            log.debug("Gemini generateContent finished in {} ms", elapsedMillis);
        }

        String text = response == null ? "" : response.text();
        log.debug("Response: {}", text);
        return parseDraft(text);
    }

    private Content geminiContent(ScheduleAiPrompt prompt, byte[] audioBytes, String mimeType) {
        return Content.fromParts(
                Part.fromText(prompt.userPrompt()), Part.fromBytes(audioBytes, mimeType));
    }

    private GenerateContentConfig geminiConfig(ScheduleAiPrompt prompt) {
        Schema schema =
                Schema.builder()
                        .type(Known.OBJECT)
                        .properties(
                                Map.of(
                                        "title",
                                        stringSchema(),
                                        "description",
                                        stringSchema(),
                                        "category",
                                        stringSchema(),
                                        "start_date",
                                        dateSchema(),
                                        "end_date",
                                        dateSchema(),
                                        "schedule_type",
                                        scheduleTypeSchema(),
                                        "status",
                                        scheduleStatusSchema(),
                                        "priority",
                                        prioritySchema(),
                                        "completion_mode",
                                        completionModeSchema(),
                                        "original_text",
                                        stringSchema(),
                                        "recurrence_rule",
                                        stringSchema(),
                                        "reminder_rule",
                                        stringSchema()))
                        .required(List.of("title", "start_date", "end_date"))
                        .propertyOrdering(
                                List.of(
                                        "title",
                                        "description",
                                        "category",
                                        "start_date",
                                        "end_date",
                                        "schedule_type",
                                        "status",
                                        "priority",
                                        "completion_mode",
                                        "original_text",
                                        "recurrence_rule",
                                        "reminder_rule"))
                        .build();
        return GenerateContentConfig.builder()
                .systemInstruction(Content.fromParts(Part.fromText(prompt.systemPrompt())))
                .responseMimeType("application/json")
                .candidateCount(1)
                .responseSchema(schema)
                .thinkingConfig(ThinkingConfig.builder().thinkingLevel("MINIMAL"))
                .build();
    }

    private Schema stringSchema() {
        return Schema.builder().type(Known.STRING).build();
    }

    private Schema dateSchema() {
        return Schema.builder().type(Known.STRING).format("date").build();
    }

    private Schema enumSchema(List<String> allowedValues) {
        return Schema.builder().type(Known.STRING).enumValues(allowedValues).build();
    }

    private Schema scheduleTypeSchema() {
        return enumSchema(List.of("EVENT", "DEADLINE", "ROUTINE", "CONDITIONAL_ROUTINE",
                "PERIODIC_TASK", "PROJECT_TASK", "REMINDER", "MAINTENANCE"));
    }

    private Schema scheduleStatusSchema() {
        return enumSchema(List.of("ACTIVE", "PAUSED", "COMPLETED", "CANCELLED", "ARCHIVED"));
    }

    private Schema prioritySchema() {
        return enumSchema(List.of("LOW", "NORMAL", "HIGH", "CRITICAL"));
    }

    private Schema completionModeSchema() {
        return enumSchema(List.of("CHECK", "COUNT", "DURATION", "PROGRESS", "AUTO"));
    }

    private ParsedScheduleDraft parseDraft(String rawText) {
        try {
            JsonNode json = jsonMapper.readTree(rawText.trim());
            String title = json.path("title").asString("").trim();
            if (title.isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY, "AI response did not include a title");
            }
            LocalDate start = parseDate(json.path("start_date").asString(null), LocalDate.now());
            LocalDate end = parseDate(json.path("end_date").asString(null), start);
            if (end.isBefore(start)) {
                end = start;
            }
            return new ParsedScheduleDraft(
                    title,
                    json.path("description").asString("").trim(),
                    json.path("category").asString("").trim(),
                    start.toString(),
                    end.toString(),
                    normalizedOrDefault(json.path("schedule_type").asString(""), "PERIODIC_TASK"),
                    normalizedOrDefault(json.path("status").asString(""), "ACTIVE"),
                    normalizedOrDefault(json.path("priority").asString(""), "NORMAL"),
                    normalizedOrDefault(json.path("completion_mode").asString(""), "CHECK"),
                    nullIfBlank(json.path("original_text").asString("")),
                    nullIfBlank(json.path("recurrence_rule").asString("")),
                    nullIfBlank(json.path("reminder_rule").asString("")));
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, "AI response could not be parsed", exception);
        }
    }

    private LocalDate parseDate(String value, LocalDate fallback) {
        try {
            return value == null || value.isBlank() ? fallback : LocalDate.parse(value.trim());
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private String normalizedOrDefault(String value, String fallback) {
        String normalized = value == null ? "" : value.trim().toUpperCase();
        return normalized.isBlank() ? fallback : normalized;
    }

    private String nullIfBlank(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
