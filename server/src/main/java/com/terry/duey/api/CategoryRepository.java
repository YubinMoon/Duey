package com.terry.duey.api;

import com.terry.duey.api.CategoryDto.CategoryResponse;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CategoryRepository {
    private final JdbcClient jdbcClient;

    public CategoryRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<CategoryResponse> list(String userId, boolean includeDeleted, int page, int size) {
        return jdbcClient
                .sql(
                        """
                        SELECT id, name, sort_order, created_at, updated_at, deleted_at
                        FROM categories
                        WHERE user_id = :userId %s
                        ORDER BY sort_order ASC, name ASC
                        LIMIT :limit OFFSET :offset
                        """
                                .formatted(deletedFilter(includeDeleted)))
                .param("userId", userId)
                .param("limit", size)
                .param("offset", PageSupport.offset(page, size))
                .query(this::mapCategory)
                .list();
    }

    public long count(String userId, boolean includeDeleted) {
        return jdbcClient
                .sql(
                        """
                        SELECT COUNT(*)
                        FROM categories
                        WHERE user_id = :userId %s
                        """
                                .formatted(deletedFilter(includeDeleted)))
                .param("userId", userId)
                .query(Long.class)
                .single();
    }

    public Optional<CategoryResponse> find(String userId, String id, boolean includeDeleted) {
        return jdbcClient
                .sql(
                        """
                        SELECT id, name, sort_order, created_at, updated_at, deleted_at
                        FROM categories
                        WHERE user_id = :userId AND id = :id %s
                        """
                                .formatted(deletedFilter(includeDeleted)))
                .param("userId", userId)
                .param("id", id)
                .query(this::mapCategory)
                .optional();
    }

    public boolean existsByName(String userId, String name, String exceptId) {
        String exceptFilter = exceptId == null || exceptId.isBlank() ? "" : "AND id <> :exceptId";
        JdbcClient.StatementSpec spec =
                jdbcClient
                        .sql(
                                """
                                SELECT COUNT(*)
                                FROM categories
                                WHERE user_id = :userId AND name = :name %s
                                """
                                        .formatted(exceptFilter))
                        .param("userId", userId)
                        .param("name", name);
        if (!exceptFilter.isBlank()) {
            spec = spec.param("exceptId", exceptId);
        }
        return spec.query(Integer.class).single() > 0;
    }

    public void insert(
            String id,
            String userId,
            String name,
            int sortOrder,
            String now,
            String serverUpdatedAt) {
        jdbcClient
                .sql(
                        """
                        INSERT INTO categories (
                            id, user_id, name, sort_order, created_at, updated_at, server_updated_at
                        ) VALUES (
                            :id, :userId, :name, :sortOrder, :createdAt, :updatedAt, :serverUpdatedAt
                        )
                        """)
                .param("id", id)
                .param("userId", userId)
                .param("name", name)
                .param("sortOrder", sortOrder)
                .param("createdAt", now)
                .param("updatedAt", now)
                .param("serverUpdatedAt", serverUpdatedAt)
                .update();
    }

    public void update(
            String userId,
            String id,
            String name,
            int sortOrder,
            String now,
            String serverUpdatedAt) {
        jdbcClient
                .sql(
                        """
                        UPDATE categories
                        SET name = :name,
                            sort_order = :sortOrder,
                            updated_at = :updatedAt,
                            server_updated_at = :serverUpdatedAt
                        WHERE user_id = :userId AND id = :id AND deleted_at IS NULL
                        """)
                .param("name", name)
                .param("sortOrder", sortOrder)
                .param("updatedAt", now)
                .param("serverUpdatedAt", serverUpdatedAt)
                .param("userId", userId)
                .param("id", id)
                .update();
    }

    public void clearTodoReferences(
            String userId, String categoryId, String now, String serverUpdatedAt) {
        jdbcClient
                .sql(
                        """
                        UPDATE todos
                        SET category_id = NULL,
                            updated_at = :updatedAt,
                            server_updated_at = :serverUpdatedAt
                        WHERE user_id = :userId AND category_id = :categoryId AND deleted_at IS NULL
                        """)
                .param("updatedAt", now)
                .param("serverUpdatedAt", serverUpdatedAt)
                .param("userId", userId)
                .param("categoryId", categoryId)
                .update();
    }

    public void clearRecurringTemplateReferences(
            String userId, String categoryId, String now, String serverUpdatedAt) {
        jdbcClient
                .sql(
                        """
                        UPDATE recurring_templates
                        SET category_id = NULL,
                            updated_at = :updatedAt,
                            server_updated_at = :serverUpdatedAt
                        WHERE user_id = :userId AND category_id = :categoryId AND deleted_at IS NULL
                        """)
                .param("updatedAt", now)
                .param("serverUpdatedAt", serverUpdatedAt)
                .param("userId", userId)
                .param("categoryId", categoryId)
                .update();
    }

    public void softDelete(String userId, String id, String now, String serverUpdatedAt) {
        jdbcClient
                .sql(
                        """
                        UPDATE categories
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

    private CategoryResponse mapCategory(java.sql.ResultSet rs, int rowNum)
            throws java.sql.SQLException {
        return new CategoryResponse(
                rs.getString("id"),
                rs.getString("name"),
                rs.getInt("sort_order"),
                rs.getString("created_at"),
                rs.getString("updated_at"),
                rs.getString("deleted_at"));
    }

    private String deletedFilter(boolean includeDeleted) {
        return includeDeleted ? "" : "AND deleted_at IS NULL";
    }
}
