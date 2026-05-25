package com.terry.duey.auth;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.terry.duey.config.DueyProperties;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class JwtService {
    private static final int MIN_HS256_SECRET_BYTES = 32;
    private static final String TOKEN_TYPE_CLAIM = "type";
    private static final String ACCESS_TOKEN_TYPE = "access";
    private static final String REFRESH_TOKEN_TYPE = "refresh";

    private final DueyProperties properties;
    private final byte[] secretBytes;

    public JwtService(DueyProperties properties) {
        this.properties = properties;
        this.secretBytes = validatedSecretBytes(properties.auth().jwtSecret());
    }

    public String issueAccessToken(String userId) {
        return issueToken(
                userId,
                ACCESS_TOKEN_TYPE,
                Instant.now().plusSeconds(properties.auth().accessTokenMinutes() * 60));
    }

    public String issueRefreshToken(String userId) {
        return issueToken(
                userId,
                REFRESH_TOKEN_TYPE,
                Instant.now().plusSeconds(properties.auth().refreshTokenDays() * 24 * 60 * 60));
    }

    public Optional<String> parseUserId(String token) {
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            if (!jwt.verify(new MACVerifier(secretBytes()))) {
                return Optional.empty();
            }
            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            if (claims.getExpirationTime() == null
                    || claims.getExpirationTime().before(new Date())) {
                return Optional.empty();
            }
            if (!ACCESS_TOKEN_TYPE.equals(claims.getStringClaim(TOKEN_TYPE_CLAIM))) {
                return Optional.empty();
            }
            return Optional.ofNullable(claims.getSubject());
        } catch (JOSEException | ParseException ignored) {
            return Optional.empty();
        }
    }

    private String issueToken(String userId, String tokenType, Instant expiresAt) {
        try {
            JWTClaimsSet claims =
                    new JWTClaimsSet.Builder()
                            .subject(userId)
                            .claim(TOKEN_TYPE_CLAIM, tokenType)
                            .expirationTime(Date.from(expiresAt))
                            .issueTime(new Date())
                            .build();
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            jwt.sign(new MACSigner(secretBytes()));
            return jwt.serialize();
        } catch (JOSEException exception) {
            throw new IllegalStateException("Unable to issue token", exception);
        }
    }

    private byte[] secretBytes() {
        return secretBytes;
    }

    private static byte[] validatedSecretBytes(String jwtSecret) {
        byte[] bytes = jwtSecret == null ? new byte[0] : jwtSecret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_HS256_SECRET_BYTES) {
            throw new IllegalStateException(
                    "duey.auth.jwt-secret must be at least 32 bytes for HS256 JWT signing");
        }
        return bytes;
    }
}
