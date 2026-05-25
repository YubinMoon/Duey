package com.terry.duey.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.terry.duey.config.DueyProperties;
import org.junit.jupiter.api.Test;

class JwtServiceTest {
    private final JwtService jwtService =
            new JwtService(
                    new DueyProperties(
                            new DueyProperties.Auth(
                                    "test-google-client",
                                    "test-secret-test-secret-test-secret-test-secret",
                                    null,
                                    30,
                                    30),
                            new DueyProperties.Ai("mock", "test-key", "test-model")));

    @Test
    void parseUserId_acceptsAccessToken() {
        String token = jwtService.issueAccessToken("user-1");

        assertEquals("user-1", jwtService.parseUserId(token).orElseThrow());
    }

    @Test
    void parseUserId_rejectsRefreshToken() {
        String token = jwtService.issueRefreshToken("user-1");

        assertTrue(jwtService.parseUserId(token).isEmpty());
    }

    @Test
    void constructor_rejectsShortJwtSecret() {
        IllegalStateException exception =
                assertThrows(
                        IllegalStateException.class,
                        () -> new JwtService(propertiesWithJwtSecret("too-short")));

        assertTrue(exception.getMessage().contains("at least 32 bytes"));
    }

    private static DueyProperties propertiesWithJwtSecret(String jwtSecret) {
        return new DueyProperties(
                new DueyProperties.Auth("test-google-client", jwtSecret, null, 30, 30),
                new DueyProperties.Ai("mock", "test-key", "test-model"));
    }
}
