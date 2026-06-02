package com.terry.duey.api;

import com.terry.duey.api.TodoDto.TodoResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class TodoRepository {
    private final JdbcClient jdbcClient;

    public TodoRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<TodoResponse> list(String userId, TodoSearch search, int page, int size) {
        QueryParts query = queryParts(userId, search);
        JdbcClient.StatementSpec spec =
                bind(
                        """
                        SELECT id, title, description, category_id, start_date, end_date,
                               is_completed, recurring_template_id, recurring_occurrence_date,
                               display_policy, status, priority, original_text, recurrence_rule,
                               reminder_rule, completion_mode, created_at, updated_at, deleted_at
                        FROM todos
                        %s
                        ORDER BY start_date ASC, end_date ASC, title ASC
                        LIMIT :limit OFFSET :offset
                        """
                                .formatted(query.where()),
                        query.params());
        return spec.param("limit", size)
                .param("offset", PageSupport.offset(page, size))
                .query(this::mapTodo)
                .list();
    }

    public long count(String userId, TodoSearch search) {
        QueryParts query = queryParts(userId, search);
        return bind(
                        """
                        SELECT COUNT(*)
                        FROM todos
                        %s
                        """
                                .formatted(query.where()),
                        query.params())
                .query(Long.class)
                .single();
    }

    public Optional<TodoResponse> find(String userId, String id, boolean includeDeleted) {
        return jdbcClient
                .sql(
                        """
                        SELECT id, title, description, category_id, start_date, end_date,
                               is_completed, recurring_template_id, recurring_occurrence_date,
                               display_policy, status, priority, original_text, recurrence_rule,
                               reminder_rule, completion_mode, created_at, updated_at, deleted_at
                        FROM todos
                        WHERE user_id = :userId AND id = :id %s
                        """
                                .formatted(includeDeleted ? "" : "AND deleted_at IS NULL"))
                .param("userId", userId)
                .param("id", id)
                .query(this::mapTodo)
                .optional();
    }

    public void insert(TodoWrite todo) {
        jdbcClient
                .sql(
                        """
                        INSERT INTO todos (
                            id, user_id, title, description, category_id, start_date, end_date,
                            is_completed, recurring_template_id, recurring_occurrence_date,
                            display_policy, status, priority, original_text, recurrence_rule,
                            reminder_rule, completion_mode, created_at, updated_at,
                            server_updated_at, deleted_at
                        ) VALUES (
                            :id, :userId, :title, :description, :categoryId, :startDate, :endDate,
                            :completed, :recurringTemplateId, :recurringOccurrenceDate,
                            :displayPolicy, :status, :priority, :originalText, :recurrenceRule,
                            :reminderRule, :completionMode, :createdAt, :updatedAt,
                            :serverUpdatedAt, :deletedAt
                        )
                        """)
                .param("id", todo.id())
                .param("userId", todo.userId())
                .param("title", todo.title())
                .param("description", todo.description())
                .param("categoryId", todo.categoryId())
                .param("startDate", todo.startDate())
                .param("endDate", todo.endDate())
                .param("completed", todo.completed() ? 1 : 0)
                .param("recurringTemplateId", todo.recurringTemplateId())
                .param("recurringOccurrenceDate", todo.recurringOccurrenceDate())
                .param("displayPolicy", todo.displayPolicy())
                .param("status", todo.status())
                .param("priority", todo.priority())
                .param("originalText", todo.originalText())
                .param("recurrenceRule", todo.recurrenceRule())
                .param("reminderRule", todo.reminderRule())
                .param("completionMode", todo.completionMode())
                .param("createdAt", todo.createdAt())
                .param("updatedAt", todo.updatedAt())
                .param("serverUpdatedAt", todo.serverUpdatedAt())
                .param("deletedAt", todo.deletedAt())
                .update();
    }

    public void update(TodoWrite todo) {
        jdbcClient
                .sql(
                        """
                        UPDATE todos
                        SET title = :title,
                            description = :description,
                            category_id = :categoryId,
                            start_date = :startDate,
                            end_date = :endDate,
                            is_completed = :completed,
                            recurring_template_id = :recurringTemplateId,
                            recurring_occurrence_date = :recurringOccurrenceDate,
                            display_policy = :displayPolicy,
                            status = :status,
                            priority = :priority,
                            original_text = :originalText,
                            recurrence_rule = :recurrenceRule,
                            reminder_rule = :reminderRule,
                            completion_mode = :completionMode,
                            updated_at = :updatedAt,
                            server_updated_at = :serverUpdatedAt
                        WHERE user_id = :userId AND id = :id AND deleted_at IS NULL
                        """)
                .param("title", todo.title())
                .param("description", todo.description())
                .param("categoryId", todo.categoryId())
                .param("startDate", todo.startDate())
                .param("endDate", todo.endDate())
                .param("completed", todo.completed() ? 1 : 0)
                .param("recurringTemplateId", todo.recurringTemplateId())
                .param("recurringOccurrenceDate", todo.recurringOccurrenceDate())
                .param("displayPolicy", todo.displayPolicy())
                .param("status", todo.status())
                .param("priority", todo.priority())
                .param("originalText", todo.originalText())
                .param("recurrenceRule", todo.recurrenceRule())
                .param("reminderRule", todo.reminderRule())
                .param("completionMode", todo.completionMode())
                .param("updatedAt", todo.updatedAt())
                .param("serverUpdatedAt", todo.serverUpdatedAt())
                .param("userId", todo.userId())
                .param("id", todo.id())
                .update();
    }

    public void softDelete(String userId, String id, String now, String serverUpdatedAt) {
        jdbcClient
                .sql(
                        """
                        UPDATE todos
                        SET deleted_at = :deletedAt,
                            updated_at = :updatedAt,
                            server_updated_at = :serverUpdatedAt
                        WHERE user_id = :userId AND id = :id AND deleted_at IS NULL
                        """)
                .param("deletedAt", now)
                .param("updatedAt", now)
                .param("serverUpdatedAt", serverUpdatedAt)
                .param("userId", userId)
                .param("id", id)
                .update();
    }

    private QueryParts queryParts(String userId, TodoSearch search) {
        StringBuilder where = new StringBuilder("WHERE user_id = :userId");
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("userId", userId);
        if (!search.includeDeleted()) {
            where.append(" AND deleted_at IS NULL");
        }
        if (hasText(search.from())) {
            where.append(" AND end_date >= :fromDate");
            params.put("fromDate", search.from());
        }
        if (hasText(search.to())) {
            where.append(" AND start_date <= :toDate");
            params.put("toDate", search.to());
        }
        if (hasText(search.categoryId())) {
            where.append(" AND category_id = :categoryId");
            params.put("categoryId", search.categoryId());
        }
        if (hasText(search.status())) {
            where.append(" AND status = :status");
            params.put("status", search.status());
        }
        if (search.completed() != null) {
            where.append(" AND is_completed = :completed");
            params.put("completed", search.completed() ? 1 : 0);
        }
        if (hasText(search.q())) {
            where.append(
                    """
                     AND (
                        LOWER(title) LIKE :query
                        OR LOWER(description) LIKE :query
                        OR LOWER(COALESCE(original_text, '')) LIKE :query
                     )
                    """);
            params.put("query", "%" + search.q().toLowerCase() + "%");
        }
        return new QueryParts(where.toString(), params);
    }

    private JdbcClient.StatementSpec bind(String sql, Map<String, Object> params) {
        JdbcClient.StatementSpec spec = jdbcClient.sql(sql);
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            spec = spec.param(entry.getKey(), entry.getValue());
        }
        return spec;
    }

    private TodoResponse mapTodo(ResultSet rs, int rowNum) throws SQLException {
        return new TodoResponse(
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
                rs.getString("deleted_at"));
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private record QueryParts(String where, Map<String, Object> params) {}

    public record TodoSearch(
            String from,
            String to,
            String categoryId,
            String status,
            Boolean completed,
            String q,
            boolean includeDeleted) {}

    public record TodoWrite(
            String id,
            String userId,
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
            String serverUpdatedAt,
            String deletedAt) {}
}
