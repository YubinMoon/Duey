package com.terry.duey.api;

import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class IdempotencyRepository {
    private final JdbcClient jdbcClient;

    public IdempotencyRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public Optional<IdempotencyRecord> find(String userId, String endpoint, String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        return jdbcClient
                .sql(
                        """
                        SELECT resource_type, resource_id
                        FROM idempotency_keys
                        WHERE user_id = :userId AND endpoint = :endpoint AND idempotency_key = :key
                        """)
                .param("userId", userId)
                .param("endpoint", endpoint)
                .param("key", key)
                .query(
                        (rs, rowNum) ->
                                new IdempotencyRecord(
                                        rs.getString("resource_type"), rs.getString("resource_id")))
                .optional();
    }

    public void save(
            String userId, String endpoint, String key, String resourceType, String resourceId) {
        if (key == null || key.isBlank()) {
            return;
        }
        jdbcClient
                .sql(
                        """
                        INSERT INTO idempotency_keys (
                            user_id, endpoint, idempotency_key, resource_type, resource_id, created_at
                        ) VALUES (
                            :userId, :endpoint, :key, :resourceType, :resourceId, :createdAt
                        )
                        """)
                .param("userId", userId)
                .param("endpoint", endpoint)
                .param("key", key)
                .param("resourceType", resourceType)
                .param("resourceId", resourceId)
                .param("createdAt", Instant.now().toString())
                .update();
    }

    public record IdempotencyRecord(String resourceType, String resourceId) {}
}
