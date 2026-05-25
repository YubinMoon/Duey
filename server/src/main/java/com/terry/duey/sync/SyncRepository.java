package com.terry.duey.sync;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class SyncRepository {
    private static final Logger log = LoggerFactory.getLogger(SyncRepository.class);
    private static final String EMPTY_SERVER_CURSOR = "1970-01-01T00:00:00.000000000Z";
    private static final DateTimeFormatter SERVER_CURSOR_FORMATTER =
            new DateTimeFormatterBuilder().appendInstant(9).toFormatter();

    private final JdbcClient jdbcClient;

    public SyncRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public SyncPayload snapshot(String userId) {
        String cursor = currentSyncCursor(userId);
        SyncPayload payload =
                new SyncPayload(
                        categories(userId, null, cursor),
                        todos(userId, null, cursor),
                        recurringTemplates(userId, null, cursor));
        log.debug("Sync snapshot userId={} {}", userId, summary(payload));
        return payload;
    }

    @Transactional
    public SyncChangeSet changes(String userId, String since) {
        String cursor = currentSyncCursor(userId);
        String querySince = normalizedCursor(since);
        SyncChangeSet response =
                response(
                        cursor,
                        since,
                        categories(userId, querySince, cursor),
                        todos(userId, querySince, cursor),
                        recurringTemplates(userId, querySince, cursor));
        log.debug(
                "Sync changes loaded userId={} since={} {}",
                userId,
                value(since),
                summary(response));
        return response;
    }

    @Transactional
    public SyncChangeSet applyChanges(String userId, SyncChangeSet request) {
        SyncChangeSet safeRequest = request == null ? emptyRequest(null) : request;

        safeRequest.categories().forEach(category -> upsertCategory(userId, category));
        safeRequest
                .recurringTemplates()
                .forEach(template -> upsertRecurringTemplate(userId, template));
        safeRequest.todos().forEach(todo -> upsertTodo(userId, todo));

        String cursor = currentSyncCursor(userId);
        String querySince = normalizedCursor(safeRequest.baseCursor());
        SyncChangeSet response =
                response(
                        cursor,
                        safeRequest.baseCursor(),
                        categories(userId, querySince, cursor),
                        todos(userId, querySince, cursor),
                        recurringTemplates(userId, querySince, cursor));
        log.debug(
                "Sync changes applied userId={} request={} response={}",
                userId,
                summary(safeRequest),
                summary(response));
        return response;
    }

    @Transactional
    public SyncChangeSet fullSync(String userId, SyncChangeSet request) {
        if (request != null) {
            applyChanges(userId, request);
        }
        return changes(userId, null);
    }

    private List<SyncPayload.CategoryPayload> categories(
            String userId, String since, String cursor) {
        String changesFilter = changesFilter(since);
        return jdbcClient
                .sql(
                        """
                        SELECT id, name, sort_order, created_at, updated_at, deleted_at
                        FROM categories WHERE user_id = :userId %s ORDER BY sort_order ASC, name ASC
                        """
                                .formatted(changesFilter))
                .param("userId", userId)
                .param("since", since)
                .param("cursor", cursor)
                .query(
                        (rs, rowNum) ->
                                new SyncPayload.CategoryPayload(
                                        rs.getString("id"),
                                        rs.getString("name"),
                                        rs.getInt("sort_order"),
                                        rs.getString("created_at"),
                                        rs.getString("updated_at"),
                                        rs.getString("deleted_at")))
                .list();
    }

    private List<SyncPayload.TodoPayload> todos(String userId, String since, String cursor) {
        String changesFilter = changesFilter(since);
        return jdbcClient
                .sql(
                        """
                        SELECT id, title, description, category_id, start_date, end_date, is_completed,
                               recurring_template_id, recurring_occurrence_date, display_policy, status, priority,
                               original_text, recurrence_rule, reminder_rule, completion_mode,
                               created_at, updated_at, deleted_at
                        FROM todos WHERE user_id = :userId %s ORDER BY start_date ASC, end_date ASC, title ASC
                        """
                                .formatted(changesFilter))
                .param("userId", userId)
                .param("since", since)
                .param("cursor", cursor)
                .query(
                        (rs, rowNum) ->
                                new SyncPayload.TodoPayload(
                                        rs.getString("id"),
                                        rs.getString("title"),
                                        rs.getString("description"),
                                        rs.getString("category_id"),
                                        rs.getString("start_date"),
                                        rs.getString("end_date"),
                                        rs.getInt("is_completed") == 1,
                                        rs.getString("recurring_template_id"),
                                        rs.getString("recurring_occurrence_date"),
                                        rs.getString("display_policy"),
                                        rs.getString("status"),
                                        rs.getString("priority"),
                                        rs.getString("original_text"),
                                        rs.getString("recurrence_rule"),
                                        rs.getString("reminder_rule"),
                                        rs.getString("completion_mode"),
                                        rs.getString("created_at"),
                                        rs.getString("updated_at"),
                                        rs.getString("deleted_at")))
                .list();
    }

    private List<SyncPayload.RecurringTemplatePayload> recurringTemplates(
            String userId, String since, String cursor) {
        String changesFilter = changesFilter(since);
        return jdbcClient
                .sql(
                        """
                        SELECT id, title, description, category_id, repeat_start_date, repeat_end_date,
                               repeat_type, weekly_days, monthly_day, period_length_days, last_generated_until,
                               created_at, updated_at, deleted_at
                        FROM recurring_templates WHERE user_id = :userId %s ORDER BY repeat_start_date ASC, title ASC
                        """
                                .formatted(changesFilter))
                .param("userId", userId)
                .param("since", since)
                .param("cursor", cursor)
                .query(
                        (rs, rowNum) ->
                                new SyncPayload.RecurringTemplatePayload(
                                        rs.getString("id"),
                                        rs.getString("title"),
                                        rs.getString("description"),
                                        rs.getString("category_id"),
                                        rs.getString("repeat_start_date"),
                                        rs.getString("repeat_end_date"),
                                        rs.getString("repeat_type"),
                                        rs.getString("weekly_days"),
                                        rs.getInt("monthly_day"),
                                        rs.getInt("period_length_days"),
                                        rs.getString("last_generated_until"),
                                        rs.getString("created_at"),
                                        rs.getString("updated_at"),
                                        rs.getString("deleted_at")))
                .list();
    }

    private String upsertCategory(String userId, SyncPayload.CategoryPayload category) {
        String id = idOrNew(category.id());
        String serverUpdatedAt = nextSyncCursor(userId);
        if (exists("categories", userId, id)) {
            if (shouldApply("categories", userId, id, category.updatedAt())) {
                jdbcClient
                        .sql(
                                """
                                UPDATE categories SET name = :name, sort_order = :sortOrder,
                                       updated_at = :updatedAt, server_updated_at = :serverUpdatedAt,
                                       deleted_at = :deletedAt
                                WHERE user_id = :userId AND id = :id
                                """)
                        .param("name", category.name())
                        .param("sortOrder", category.sortOrder())
                        .param("updatedAt", timestamp(category.updatedAt()))
                        .param("serverUpdatedAt", serverUpdatedAt)
                        .param("deletedAt", category.deletedAt())
                        .param("userId", userId)
                        .param("id", id)
                        .update();
                log.debug("Sync category updated userId={} id={}", userId, id);
            } else {
                log.debug("Sync category skipped older update userId={} id={}", userId, id);
            }
        } else {
            jdbcClient
                    .sql(
                            """
                            INSERT INTO categories (
                                id, user_id, name, sort_order, created_at, updated_at, server_updated_at, deleted_at
                            ) VALUES (
                                :id, :userId, :name, :sortOrder, :createdAt, :updatedAt, :serverUpdatedAt, :deletedAt
                            )
                            """)
                    .param("id", id)
                    .param("userId", userId)
                    .param("name", category.name())
                    .param("sortOrder", category.sortOrder())
                    .param("createdAt", timestamp(category.createdAt()))
                    .param("updatedAt", timestamp(category.updatedAt()))
                    .param("serverUpdatedAt", serverUpdatedAt)
                    .param("deletedAt", category.deletedAt())
                    .update();
            log.debug("Sync category inserted userId={} id={}", userId, id);
        }
        return id;
    }

    private String upsertTodo(String userId, SyncPayload.TodoPayload todo) {
        String id = idOrNew(todo.id());
        String serverUpdatedAt = nextSyncCursor(userId);
        if (exists("todos", userId, id)) {
            if (shouldApply("todos", userId, id, todo.updatedAt())) {
                jdbcClient
                        .sql(
                                """
                               UPDATE todos SET title = :title, description = :description, category_id = :categoryId,
                                       start_date = :startDate, end_date = :endDate, is_completed = :completed,
                                       recurring_template_id = :recurringTemplateId,
                                       recurring_occurrence_date = :recurringOccurrenceDate,
                                       display_policy = :displayPolicy, status = :status, priority = :priority,
                                       original_text = :originalText, recurrence_rule = :recurrenceRule,
                                       reminder_rule = :reminderRule, completion_mode = :completionMode,
                                       updated_at = :updatedAt, server_updated_at = :serverUpdatedAt,
                                       deleted_at = :deletedAt
                                WHERE user_id = :userId AND id = :id
                                """)
                        .param("title", todo.title())
                        .param("description", value(todo.description()))
                        .param("categoryId", todo.categoryId())
                        .param("startDate", todo.startDate())
                        .param("endDate", todo.endDate())
                        .param("completed", todo.completed() ? 1 : 0)
                        .param("recurringTemplateId", todo.recurringTemplateId())
                        .param("recurringOccurrenceDate", todo.recurringOccurrenceDate())
                        .param("displayPolicy", valueOrDefault(todo.displayPolicy(), "DATE_RANGE"))
                        .param("status", valueOrDefault(todo.status(), "ACTIVE"))
                        .param("priority", valueOrDefault(todo.priority(), "NORMAL"))
                        .param("originalText", todo.originalText())
                        .param("recurrenceRule", todo.recurrenceRule())
                        .param("reminderRule", todo.reminderRule())
                        .param("completionMode", valueOrDefault(todo.completionMode(), "CHECK"))
                        .param("updatedAt", timestamp(todo.updatedAt()))
                        .param("serverUpdatedAt", serverUpdatedAt)
                        .param("deletedAt", todo.deletedAt())
                        .param("userId", userId)
                        .param("id", id)
                        .update();
                log.debug("Sync todo updated userId={} id={}", userId, id);
            } else {
                log.debug("Sync todo skipped older update userId={} id={}", userId, id);
            }
        } else {
            jdbcClient
                    .sql(
                            """
                            INSERT INTO todos (
                                id, user_id, title, description, category_id, start_date, end_date, is_completed,
                                recurring_template_id, recurring_occurrence_date, display_policy, status, priority,
                                original_text, recurrence_rule, reminder_rule, completion_mode,
                                created_at, updated_at, server_updated_at, deleted_at
                            ) VALUES (
                                :id, :userId, :title, :description, :categoryId, :startDate, :endDate, :completed,
                                :recurringTemplateId, :recurringOccurrenceDate, :displayPolicy, :status, :priority,
                                :originalText, :recurrenceRule, :reminderRule, :completionMode,
                                :createdAt, :updatedAt, :serverUpdatedAt, :deletedAt
                            )
                            """)
                    .param("id", id)
                    .param("userId", userId)
                    .param("title", todo.title())
                    .param("description", value(todo.description()))
                    .param("categoryId", todo.categoryId())
                    .param("startDate", todo.startDate())
                    .param("endDate", todo.endDate())
                    .param("completed", todo.completed() ? 1 : 0)
                    .param("recurringTemplateId", todo.recurringTemplateId())
                    .param("recurringOccurrenceDate", todo.recurringOccurrenceDate())
                    .param("displayPolicy", valueOrDefault(todo.displayPolicy(), "DATE_RANGE"))
                    .param("status", valueOrDefault(todo.status(), "ACTIVE"))
                    .param("priority", valueOrDefault(todo.priority(), "NORMAL"))
                    .param("originalText", todo.originalText())
                    .param("recurrenceRule", todo.recurrenceRule())
                    .param("reminderRule", todo.reminderRule())
                    .param("completionMode", valueOrDefault(todo.completionMode(), "CHECK"))
                    .param("createdAt", timestamp(todo.createdAt()))
                    .param("updatedAt", timestamp(todo.updatedAt()))
                    .param("serverUpdatedAt", serverUpdatedAt)
                    .param("deletedAt", todo.deletedAt())
                    .update();
            log.debug("Sync todo inserted userId={} id={}", userId, id);
        }
        return id;
    }

    private String upsertRecurringTemplate(
            String userId, SyncPayload.RecurringTemplatePayload template) {
        String id = idOrNew(template.id());
        String serverUpdatedAt = nextSyncCursor(userId);
        if (exists("recurring_templates", userId, id)) {
            if (shouldApply("recurring_templates", userId, id, template.updatedAt())) {
                jdbcClient
                        .sql(
                                """
                                UPDATE recurring_templates SET title = :title, description = :description,
                                       category_id = :categoryId, repeat_start_date = :repeatStartDate,
                                       repeat_end_date = :repeatEndDate, repeat_type = :repeatType,
                                       weekly_days = :weeklyDays, monthly_day = :monthlyDay,
                                       period_length_days = :periodLengthDays,
                                       last_generated_until = :lastGeneratedUntil,
                                       updated_at = :updatedAt, server_updated_at = :serverUpdatedAt,
                                       deleted_at = :deletedAt
                                WHERE user_id = :userId AND id = :id
                                """)
                        .param("title", template.title())
                        .param("description", value(template.description()))
                        .param("categoryId", template.categoryId())
                        .param("repeatStartDate", template.repeatStartDate())
                        .param("repeatEndDate", template.repeatEndDate())
                        .param("repeatType", template.repeatType())
                        .param("weeklyDays", value(template.weeklyDays()))
                        .param("monthlyDay", template.monthlyDay())
                        .param("periodLengthDays", template.periodLengthDays())
                        .param("lastGeneratedUntil", template.lastGeneratedUntil())
                        .param("updatedAt", timestamp(template.updatedAt()))
                        .param("serverUpdatedAt", serverUpdatedAt)
                        .param("deletedAt", template.deletedAt())
                        .param("userId", userId)
                        .param("id", id)
                        .update();
                log.debug("Sync recurring template updated userId={} id={}", userId, id);
            } else {
                log.debug(
                        "Sync recurring template skipped older update userId={} id={}", userId, id);
            }
        } else {
            jdbcClient
                    .sql(
                            """
                            INSERT INTO recurring_templates (
                                id, user_id, title, description, category_id, repeat_start_date, repeat_end_date,
                                repeat_type, weekly_days, monthly_day, period_length_days, last_generated_until,
                                created_at, updated_at, server_updated_at, deleted_at
                            ) VALUES (
                                :id, :userId, :title, :description, :categoryId, :repeatStartDate, :repeatEndDate,
                                :repeatType, :weeklyDays, :monthlyDay, :periodLengthDays, :lastGeneratedUntil,
                                :createdAt, :updatedAt, :serverUpdatedAt, :deletedAt
                            )
                            """)
                    .param("id", id)
                    .param("userId", userId)
                    .param("title", template.title())
                    .param("description", value(template.description()))
                    .param("categoryId", template.categoryId())
                    .param("repeatStartDate", template.repeatStartDate())
                    .param("repeatEndDate", template.repeatEndDate())
                    .param("repeatType", template.repeatType())
                    .param("weeklyDays", value(template.weeklyDays()))
                    .param("monthlyDay", template.monthlyDay())
                    .param("periodLengthDays", template.periodLengthDays())
                    .param("lastGeneratedUntil", template.lastGeneratedUntil())
                    .param("createdAt", timestamp(template.createdAt()))
                    .param("updatedAt", timestamp(template.updatedAt()))
                    .param("serverUpdatedAt", serverUpdatedAt)
                    .param("deletedAt", template.deletedAt())
                    .update();
            log.debug("Sync recurring template inserted userId={} id={}", userId, id);
        }
        return id;
    }

    private boolean exists(String table, String userId, String id) {
        return jdbcClient
                        .sql(
                                "SELECT COUNT(*) FROM "
                                        + table
                                        + " WHERE user_id = :userId AND id = :id")
                        .param("userId", userId)
                        .param("id", id)
                        .query(Integer.class)
                        .single()
                > 0;
    }

    private String idOrNew(String id) {
        return id == null || id.isBlank() ? UUID.randomUUID().toString() : id;
    }

    private String timestamp(String value) {
        return value == null || value.isBlank() ? Instant.now().toString() : value;
    }

    private String value(String value) {
        return value == null ? "" : value;
    }

    private String valueOrDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private String changesFilter(String since) {
        if (since == null || since.isBlank()) {
            return "AND server_updated_at <= :cursor";
        }
        return "AND server_updated_at > :since AND server_updated_at <= :cursor";
    }

    private String currentSyncCursor(String userId) {
        String cursor =
                jdbcClient
                        .sql(
                                """
                                SELECT MAX(server_updated_at) FROM (
                                    SELECT server_updated_at FROM categories WHERE user_id = :userId
                                    UNION ALL
                                    SELECT server_updated_at FROM todos WHERE user_id = :userId
                                    UNION ALL
                                    SELECT server_updated_at FROM recurring_templates WHERE user_id = :userId
                                )
                                """)
                        .param("userId", userId)
                        .query(String.class)
                        .optional()
                        .orElse(null);
        return valueOrDefault(cursor, EMPTY_SERVER_CURSOR);
    }

    private String nextSyncCursor(String userId) {
        Instant now = Instant.now();
        Instant latest = Instant.parse(currentSyncCursor(userId));
        if (!now.isAfter(latest)) {
            now = latest.plusNanos(1);
        }
        return formatServerCursor(now);
    }

    private String formatServerCursor(Instant instant) {
        return SERVER_CURSOR_FORMATTER.format(instant);
    }

    private String normalizedCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return cursor;
        }
        try {
            return formatServerCursor(Instant.parse(cursor));
        } catch (DateTimeParseException ignored) {
            return cursor;
        }
    }

    private boolean shouldApply(String table, String userId, String id, String incomingUpdatedAt) {
        String currentUpdatedAt =
                jdbcClient
                        .sql(
                                "SELECT updated_at FROM "
                                        + table
                                        + " WHERE user_id = :userId AND id = :id")
                        .param("userId", userId)
                        .param("id", id)
                        .query(String.class)
                        .single();
        return !Instant.parse(timestamp(incomingUpdatedAt))
                .isBefore(Instant.parse(currentUpdatedAt));
    }

    private SyncChangeSet response(
            String serverCursor,
            String baseCursor,
            List<SyncPayload.CategoryPayload> categories,
            List<SyncPayload.TodoPayload> todos,
            List<SyncPayload.RecurringTemplatePayload> recurringTemplates) {
        return new SyncChangeSet(serverCursor, baseCursor, categories, todos, recurringTemplates);
    }

    private SyncChangeSet emptyRequest(String baseCursor) {
        return new SyncChangeSet(null, baseCursor, List.of(), List.of(), List.of());
    }

    private String summary(SyncChangeSet changeSet) {
        return "categories="
                + changeSet.categories().size()
                + " todos="
                + changeSet.todos().size()
                + " recurringTemplates="
                + changeSet.recurringTemplates().size();
    }

    private String summary(SyncPayload payload) {
        return "categories="
                + payload.categories().size()
                + " todos="
                + payload.todos().size()
                + " recurringTemplates="
                + payload.recurringTemplates().size();
    }
}
