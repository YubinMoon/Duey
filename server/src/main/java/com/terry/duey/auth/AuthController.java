package com.terry.duey.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private static final Logger logger = LoggerFactory.getLogger(AuthController.class);

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/google")
    public AuthResponse google(@Valid @RequestBody GoogleAuthRequest request) {
        logger.info(
                "POST /api/auth/google received idTokenPresent={} idTokenLength={}",
                request.idToken() != null && !request.idToken().isBlank(),
                request.idToken() == null ? 0 : request.idToken().length());
        return authService.loginWithGoogle(request.idToken());
    }

    public record GoogleAuthRequest(@NotBlank String idToken) {}

    public record AuthResponse(String accessToken, String refreshToken, UserResponse user) {}

    public record UserResponse(String id, String email, String name) {}
}
