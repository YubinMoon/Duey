package com.terry.duey.api;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class SyncCursorService {
    private static final String EMPTY_SERVER_CURSOR = "1970-01-01T00:00:00.000000000Z";
    private static final DateTimeFormatter SERVER_CURSOR_FORMATTER =
            new DateTimeFormatterBuilder().appendInstant(9).toFormatter();

    private final JdbcClient jdbcClient;

    public SyncCursorService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public String next(String userId) {
        Instant now = Instant.now();
        Instant latest = Instant.parse(current(userId));
        if (!now.isAfter(latest)) {
            now = latest.plusNanos(1);
        }
        return SERVER_CURSOR_FORMATTER.format(now);
    }

    private String current(String userId) {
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
        return cursor == null || cursor.isBlank() ? EMPTY_SERVER_CURSOR : cursor;
    }
}
