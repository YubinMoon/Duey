package com.terry.duey.sync;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class SyncRepository {
    private final JdbcClient jdbcClient;

    public SyncRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public SyncPayload snapshot(String userId) {
        return new SyncPayload(
                categories(userId, null), todos(userId, null), recurringTemplates(userId, null));
    }

    @Transactional
    public SyncChangeSet changes(String userId, String since) {
        return response(
                since,
                categories(userId, since),
                todos(userId, since),
                recurringTemplates(userId, since));
    }

    @Transactional
    public SyncChangeSet applyChanges(String userId, SyncChangeSet request) {
        SyncChangeSet safeRequest = request == null ? emptyRequest(null) : request;
        Set<String> categoryIds = new HashSet<>();
        Set<String> templateIds = new HashSet<>();
        Set<String> todoIds = new HashSet<>();

        safeRequest
                .categories()
                .forEach(category -> categoryIds.add(upsertCategory(userId, category)));
        safeRequest
                .recurringTemplates()
                .forEach(template -> templateIds.add(upsertRecurringTemplate(userId, template)));
        safeRequest.todos().forEach(todo -> todoIds.add(upsertTodo(userId, todo)));

        return response(
                safeRequest.baseCursor(),
                categories(userId, null).stream()
                        .filter(category -> categoryIds.contains(category.id()))
                        .toList(),
                todos(userId, null).stream().filter(todo -> todoIds.contains(todo.id())).toList(),
                recurringTemplates(userId, null).stream()
                        .filter(template -> templateIds.contains(template.id()))
                        .toList());
    }

    @Transactional
    public SyncChangeSet fullSync(String userId, SyncChangeSet request) {
        if (request != null) {
            applyChanges(userId, request);
        }
        return changes(userId, null);
    }

    private List<SyncPayload.CategoryPayload> categories(String userId, String since) {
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

    private List<SyncPayload.TodoPayload> todos(String userId, String since) {
        String changesFilter = changesFilter(since);
        return jdbcClient
                .sql(
                        """
                        SELECT id, title, description, category_id, start_date, end_date, is_completed,
                               recurring_template_id, recurring_occurrence_date, created_at, updated_at, deleted_at
                        FROM todos WHERE user_id = :userId %s ORDER BY start_date ASC, end_date ASC, title ASC
                        """
                                .formatted(changesFilter))
                .param("userId", userId)
                .param("since", since)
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
                                        rs.getString("created_at"),
                                        rs.getString("updated_at"),
                                        rs.getString("deleted_at")))
                .list();
    }

    private List<SyncPayload.RecurringTemplatePayload> recurringTemplates(
            String userId, String since) {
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
        if (exists("categories", userId, id)) {
            if (shouldApply("categories", userId, id, category.updatedAt())) {
                jdbcClient
                        .sql(
                                """
                                UPDATE categories SET name = :name, sort_order = :sortOrder,
                                       updated_at = :updatedAt, deleted_at = :deletedAt
                                WHERE user_id = :userId AND id = :id
                                """)
                        .param("name", category.name())
                        .param("sortOrder", category.sortOrder())
                        .param("updatedAt", timestamp(category.updatedAt()))
                        .param("deletedAt", category.deletedAt())
                        .param("userId", userId)
                        .param("id", id)
                        .update();
            }
        } else {
            jdbcClient
                    .sql(
                            """
                            INSERT INTO categories (id, user_id, name, sort_order, created_at, updated_at, deleted_at)
                            VALUES (:id, :userId, :name, :sortOrder, :createdAt, :updatedAt, :deletedAt)
                            """)
                    .param("id", id)
                    .param("userId", userId)
                    .param("name", category.name())
                    .param("sortOrder", category.sortOrder())
                    .param("createdAt", timestamp(category.createdAt()))
                    .param("updatedAt", timestamp(category.updatedAt()))
                    .param("deletedAt", category.deletedAt())
                    .update();
        }
        return id;
    }

    private String upsertTodo(String userId, SyncPayload.TodoPayload todo) {
        String id = idOrNew(todo.id());
        if (exists("todos", userId, id)) {
            if (shouldApply("todos", userId, id, todo.updatedAt())) {
                jdbcClient
                        .sql(
                                """
                                UPDATE todos SET title = :title, description = :description, category_id = :categoryId,
                                       start_date = :startDate, end_date = :endDate, is_completed = :completed,
                                       recurring_template_id = :recurringTemplateId,
                                       recurring_occurrence_date = :recurringOccurrenceDate,
                                       updated_at = :updatedAt, deleted_at = :deletedAt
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
                        .param("updatedAt", timestamp(todo.updatedAt()))
                        .param("deletedAt", todo.deletedAt())
                        .param("userId", userId)
                        .param("id", id)
                        .update();
            }
        } else {
            jdbcClient
                    .sql(
                            """
                            INSERT INTO todos (
                                id, user_id, title, description, category_id, start_date, end_date, is_completed,
                                recurring_template_id, recurring_occurrence_date, created_at, updated_at, deleted_at
                            ) VALUES (
                                :id, :userId, :title, :description, :categoryId, :startDate, :endDate, :completed,
                                :recurringTemplateId, :recurringOccurrenceDate, :createdAt, :updatedAt, :deletedAt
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
                    .param("createdAt", timestamp(todo.createdAt()))
                    .param("updatedAt", timestamp(todo.updatedAt()))
                    .param("deletedAt", todo.deletedAt())
                    .update();
        }
        return id;
    }

    private String upsertRecurringTemplate(
            String userId, SyncPayload.RecurringTemplatePayload template) {
        String id = idOrNew(template.id());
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
                                       updated_at = :updatedAt, deleted_at = :deletedAt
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
                        .param("deletedAt", template.deletedAt())
                        .param("userId", userId)
                        .param("id", id)
                        .update();
            }
        } else {
            jdbcClient
                    .sql(
                            """
                            INSERT INTO recurring_templates (
                                id, user_id, title, description, category_id, repeat_start_date, repeat_end_date,
                                repeat_type, weekly_days, monthly_day, period_length_days, last_generated_until,
                                created_at, updated_at, deleted_at
                            ) VALUES (
                                :id, :userId, :title, :description, :categoryId, :repeatStartDate, :repeatEndDate,
                                :repeatType, :weeklyDays, :monthlyDay, :periodLengthDays, :lastGeneratedUntil,
                                :createdAt, :updatedAt, :deletedAt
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
                    .param("deletedAt", template.deletedAt())
                    .update();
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

    private String changesFilter(String since) {
        if (since == null || since.isBlank()) {
            return "";
        }
        return "AND (updated_at > :since OR deleted_at > :since)";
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
            String baseCursor,
            List<SyncPayload.CategoryPayload> categories,
            List<SyncPayload.TodoPayload> todos,
            List<SyncPayload.RecurringTemplatePayload> recurringTemplates) {
        return new SyncChangeSet(
                Instant.now().toString(), baseCursor, categories, todos, recurringTemplates);
    }

    private SyncChangeSet emptyRequest(String baseCursor) {
        return new SyncChangeSet(null, baseCursor, List.of(), List.of(), List.of());
    }
}
