package com.terry.duey.auth;

import com.terry.duey.config.DueyProperties;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

@Component
@Profile("!test")
public class HttpGoogleTokenVerifier implements GoogleTokenVerifier {
    private static final Logger logger = LoggerFactory.getLogger(HttpGoogleTokenVerifier.class);

    private final DueyProperties properties;
    private final RestClient restClient;

    public HttpGoogleTokenVerifier(
            DueyProperties properties, RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.restClient = restClientBuilder.baseUrl("https://oauth2.googleapis.com").build();
    }

    @Override
    public Optional<GoogleUser> verify(String idToken) {
        if (properties.auth().googleClientId() == null
                || properties.auth().googleClientId().isBlank()) {
            logger.warn("Google token verification skipped: GOOGLE_CLIENT_ID is blank");
            return Optional.empty();
        }
        logger.info("Google tokeninfo request start idTokenLength={}", idToken.length());
        JsonNode response;
        try {
            response =
                    restClient
                            .get()
                            .uri(
                                    uriBuilder ->
                                            uriBuilder
                                                    .path("/tokeninfo")
                                                    .queryParam("id_token", idToken)
                                                    .build())
                            .retrieve()
                            .body(JsonNode.class);
        } catch (RuntimeException exception) {
            logger.warn("Google tokeninfo request failed: {}", exception.getMessage(), exception);
            return Optional.empty();
        }
        if (response == null
                || !properties.auth().googleClientId().equals(response.path("aud").asString())) {
            logger.warn(
                    "Google token verification failed: audMatches={} responsePresent={}",
                    response != null
                            && properties
                                    .auth()
                                    .googleClientId()
                                    .equals(response.path("aud").asString()),
                    response != null);
            return Optional.empty();
        }
        logger.info(
                "Google token verification success subjectPresent={} email={}",
                !response.path("sub").asString().isBlank(),
                response.path("email").asString());
        return Optional.of(
                new GoogleUser(
                        response.path("sub").asString(),
                        response.path("email").asString(),
                        response.path("name").asString(null)));
    }
}
