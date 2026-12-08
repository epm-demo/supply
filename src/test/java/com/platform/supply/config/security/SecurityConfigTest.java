package com.platform.supply.config.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.util.ReflectionTestUtils;

class SecurityConfigTest {

    private static final String ISSUER = "https://cognito-idp.us-east-1.amazonaws.com/us-east-1_example";
    private static final String ALLOWED_CLIENT_ID = "erp-client";

    private OAuth2TokenValidator<Jwt> validator;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        var decoder = new SecurityConfig().jwtDecoder(
                new SecurityProperties(ISSUER, List.of(ALLOWED_CLIENT_ID, "reporting-client")));
        validator = (OAuth2TokenValidator<Jwt>) ReflectionTestUtils.getField(decoder, "jwtValidator");
    }

    @Test
    void jwtDecoder_shouldAcceptToken_whenClientAllowedAndTokenIsAccessToken() {
        var result = validator.validate(token(claims -> { }));

        assertThat(result.hasErrors()).isFalse();
    }

    @Test
    void jwtDecoder_shouldAcceptToken_whenClientIsAnyOfAllowedIds() {
        var result = validator.validate(token(claims -> claims.claim("client_id", "reporting-client")));

        assertThat(result.hasErrors()).isFalse();
    }

    @Test
    void jwtDecoder_shouldRejectToken_whenClientIdNotAllowed() {
        var result = validator.validate(token(claims -> claims.claim("client_id", "unknown-client")));

        assertRejectedOn(result, "client_id");
    }

    @Test
    void jwtDecoder_shouldRejectToken_whenClientIdMissing() {
        var result = validator.validate(token(claims -> claims.claims(map -> map.remove("client_id"))));

        assertRejectedOn(result, "client_id");
    }

    @Test
    void jwtDecoder_shouldRejectToken_whenTokenUseIsId() {
        var result = validator.validate(token(claims -> claims.claim("token_use", "id")));

        assertRejectedOn(result, "token_use");
    }

    @Test
    void jwtDecoder_shouldRejectToken_whenTokenUseMissing() {
        var result = validator.validate(token(claims -> claims.claims(map -> map.remove("token_use"))));

        assertRejectedOn(result, "token_use");
    }

    @Test
    void jwtDecoder_shouldRejectToken_whenIssuerDiffers() {
        var result = validator.validate(token(claims -> claims.issuer("https://issuer.example.com/other")));

        assertThat(result.hasErrors()).isTrue();
    }

    @Test
    void jwtDecoder_shouldRejectToken_whenExpired() {
        var result = validator.validate(token(claims -> claims
                .issuedAt(Instant.now().minusSeconds(7200))
                .expiresAt(Instant.now().minusSeconds(3600))));

        assertThat(result.hasErrors()).isTrue();
    }

    private static Jwt token(Consumer<Jwt.Builder> customizer) {
        var builder = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .issuer(ISSUER)
                .issuedAt(Instant.now().minusSeconds(60))
                .expiresAt(Instant.now().plusSeconds(3600))
                .claim("client_id", ALLOWED_CLIENT_ID)
                .claim("token_use", "access");
        customizer.accept(builder);
        return builder.build();
    }

    private static void assertRejectedOn(OAuth2TokenValidatorResult result, String claim) {
        assertThat(result.getErrors())
                .extracting(OAuth2Error::getDescription)
                .anyMatch(d -> d.contains(claim));
    }
}
