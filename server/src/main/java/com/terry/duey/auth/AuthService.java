package com.terry.duey.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {
    private static final Logger logger = LoggerFactory.getLogger(AuthService.class);

    private final GoogleTokenVerifier googleTokenVerifier;
    private final JwtService jwtService;
    private final UserRepository userRepository;

    public AuthService(
            GoogleTokenVerifier googleTokenVerifier,
            JwtService jwtService,
            UserRepository userRepository) {
        this.googleTokenVerifier = googleTokenVerifier;
        this.jwtService = jwtService;
        this.userRepository = userRepository;
    }

    public AuthController.AuthResponse loginWithGoogle(String idToken) {
        logger.info("Google login verification start idTokenLength={}", idToken.length());
        GoogleUser googleUser =
                googleTokenVerifier
                        .verify(idToken)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.UNAUTHORIZED, "Invalid Google token"));
        logger.info(
                "Google login verified subject={} email={}",
                googleUser.subject(),
                googleUser.email());
        UserRecord user = userRepository.upsertGoogleUser(googleUser);
        logger.info("Google login user upserted userId={}", user.id());
        return new AuthController.AuthResponse(
                jwtService.issueAccessToken(user.id()),
                jwtService.issueRefreshToken(user.id()),
                new AuthController.UserResponse(user.id(), user.email(), user.name()));
    }
}
