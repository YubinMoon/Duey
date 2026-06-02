package com.terry.duey.api;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class RecurringTemplateRepository {
    private final JdbcClient jdbcClient;

    public RecurringTemplateRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<RecurringTemplateRecord> list(
            String userId, boolean includeDeleted, int page, int size) {
        return jdbcClient
                .sql(
                        """
                        SELECT id, title, description, category_id, repeat_start_date,
                               repeat_end_date, repeat_type, weekly_days, monthly_day,
                               period_length_days, last_generated_until, created_at,
                               updated_at, deleted_at
                        FROM recurring_templates
                        WHERE user_id = :userId %s
                        ORDER BY repeat_start_date ASC, title ASC
                        LIMIT :limit OFFSET :offset
                        """
                                .formatted(deletedFilter(includeDeleted)))
                .param("userId", userId)
                .param("limit", size)
                .param("offset", PageSupport.offset(page, size))
                .query(this::mapTemplate)
                .list();
    }

    public long count(String userId, boolean includeDeleted) {
        return jdbcClient
                .sql(
                        """
                        SELECT COUNT(*)
                        FROM recurring_templates
                        WHERE user_id = :userId %s
                        """
                                .formatted(deletedFilter(includeDeleted)))
                .param("userId", userId)
                .query(Long.class)
                .single();
    }

    public Optional<RecurringTemplateRecord> find(
            String userId, String id, boolean includeDeleted) {
        return jdbcClient
                .sql(
                        """
                        SELECT id, title, description, category_id, repeat_start_date,
                               repeat_end_date, repeat_type, weekly_days, monthly_day,
                               period_length_days, last_generated_until, created_at,
                               updated_at, deleted_at
                        FROM recurring_templates
                        WHERE user_id = :userId AND id = :id %s
                        """
                                .formatted(deletedFilter(includeDeleted)))
                .param("userId", userId)
                .param("id", id)
                .query(this::mapTemplate)
                .optional();
    }

    public void insert(RecurringTemplateWrite template) {
        jdbcClient
                .sql(
                        """
                        INSERT INTO recurring_templates (
                            id, user_id, title, description, category_id, repeat_start_date,
                            repeat_end_date, repeat_type, weekly_days, monthly_day,
                            period_length_days, last_generated_until, created_at, updated_at,
                            server_updated_at, deleted_at
                        ) VALUES (
                            :id, :userId, :title, :description, :categoryId, :repeatStartDate,
                            :repeatEndDate, :repeatType, :weeklyDays, :monthlyDay,
                            :periodLengthDays, :lastGeneratedUntil, :createdAt, :updatedAt,
                            :serverUpdatedAt, :deletedAt
                        )
                        """)
                .param("id", template.id())
                .param("userId", template.userId())
                .param("title", template.title())
                .param("description", template.description())
                .param("categoryId", template.categoryId())
                .param("repeatStartDate", template.repeatStartDate())
                .param("repeatEndDate", template.repeatEndDate())
                .param("repeatType", template.repeatType())
                .param("weeklyDays", template.weeklyDays())
                .param("monthlyDay", template.monthlyDay())
                .param("periodLengthDays", template.periodLengthDays())
                .param("lastGeneratedUntil", template.lastGeneratedUntil())
                .param("createdAt", template.createdAt())
                .param("updatedAt", template.updatedAt())
                .param("serverUpdatedAt", template.serverUpdatedAt())
                .param("deletedAt", template.deletedAt())
                .update();
    }

    public void update(RecurringTemplateWrite template) {
        jdbcClient
                .sql(
                        """
                        UPDATE recurring_templates
                        SET title = :title,
                            description = :description,
                            category_id = :categoryId,
                            repeat_start_date = :repeatStartDate,
                            repeat_end_date = :repeatEndDate,
                            repeat_type = :repeatType,
                            weekly_days = :weeklyDays,
                            monthly_day = :monthlyDay,
                            period_length_days = :periodLengthDays,
                            last_generated_until = :lastGeneratedUntil,
                            updated_at = :updatedAt,
                            server_updated_at = :serverUpdatedAt
                        WHERE user_id = :userId AND id = :id AND deleted_at IS NULL
                        """)
                .param("title", template.title())
                .param("description", template.description())
                .param("categoryId", template.categoryId())
                .param("repeatStartDate", template.repeatStartDate())
                .param("repeatEndDate", template.repeatEndDate())
                .param("repeatType", template.repeatType())
                .param("weeklyDays", template.weeklyDays())
                .param("monthlyDay", template.monthlyDay())
                .param("periodLengthDays", template.periodLengthDays())
                .param("lastGeneratedUntil", template.lastGeneratedUntil())
                .param("updatedAt", template.updatedAt())
                .param("serverUpdatedAt", template.serverUpdatedAt())
                .param("userId", template.userId())
                .param("id", template.id())
                .update();
    }

    public void updateLastGeneratedUntil(
            String userId,
            String id,
            String lastGeneratedUntil,
            String now,
            String serverUpdatedAt) {
        jdbcClient
                .sql(
                        """
                        UPDATE recurring_templates
                        SET last_generated_until = :lastGeneratedUntil,
                            updated_at = :updatedAt,
                            server_updated_at = :serverUpdatedAt
                        WHERE user_id = :userId AND id = :id AND deleted_at IS NULL
                        """)
                .param("lastGeneratedUntil", lastGeneratedUntil)
                .param("updatedAt", now)
                .param("serverUpdatedAt", serverUpdatedAt)
                .param("userId", userId)
                .param("id", id)
                .update();
    }

    public void detachCompletedTodos(
            String userId, String templateId, String now, String serverUpdatedAt) {
        jdbcClient
                .sql(
                        """
                        UPDATE todos
                        SET recurring_template_id = NULL,
                            recurring_occurrence_date = NULL,
                            updated_at = :updatedAt,
                            server_updated_at = :serverUpdatedAt
                        WHERE user_id = :userId
                            AND recurring_template_id = :templateId
                            AND is_completed = 1
                            AND deleted_at IS NULL
                        """)
                .param("updatedAt", now)
                .param("serverUpdatedAt", serverUpdatedAt)
                .param("userId", userId)
                .param("templateId", templateId)
                .update();
    }

    public void softDeleteIncompleteTodos(
            String userId, String templateId, String now, String serverUpdatedAt) {
        jdbcClient
                .sql(
                        """
                        UPDATE todos
                        SET deleted_at = :deletedAt,
                            updated_at = :updatedAt,
                            server_updated_at = :serverUpdatedAt
                        WHERE user_id = :userId
                            AND recurring_template_id = :templateId
                            AND is_completed = 0
                            AND deleted_at IS NULL
                        """)
                .param("deletedAt", now)
                .param("updatedAt", now)
                .param("serverUpdatedAt", serverUpdatedAt)
                .param("userId", userId)
                .param("templateId", templateId)
                .update();
    }

    public void softDelete(String userId, String id, String now, String serverUpdatedAt) {
        jdbcClient
                .sql(
                        """
                        UPDATE recurring_templates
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

    private RecurringTemplateRecord mapTemplate(ResultSet rs, int rowNum) throws SQLException {
        return new RecurringTemplateRecord(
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
                rs.getString("deleted_at"));
    }

    private String deletedFilter(boolean includeDeleted) {
        return includeDeleted ? "" : "AND deleted_at IS NULL";
    }

    public record RecurringTemplateRecord(
            String id,
            String title,
            String description,
            String categoryId,
            String repeatStartDate,
            String repeatEndDate,
            String repeatType,
            String weeklyDays,
            int monthlyDay,
            int periodLengthDays,
            String lastGeneratedUntil,
            String createdAt,
            String updatedAt,
            String deletedAt) {}

    public record RecurringTemplateWrite(
            String id,
            String userId,
            String title,
            String description,
            String categoryId,
            String repeatStartDate,
            String repeatEndDate,
            String repeatType,
            String weeklyDays,
            int monthlyDay,
            int periodLengthDays,
            String lastGeneratedUntil,
            String createdAt,
            String updatedAt,
            String serverUpdatedAt,
            String deletedAt) {}
}
