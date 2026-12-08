package com.platform.supply.config.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Named.named;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.platform.supply.support.IntegrationTest;
import com.platform.supply.support.TestTokenIssuer;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

class SecurityIT extends IntegrationTest {

    private static final String ANY_ID = "3c8a1f52-7d4e-4b19-a6c2-8e0f5d3b7a91";

    @ParameterizedTest
    @CsvSource({
            "POST, /categories",
            "GET, /categories",
            "POST, /products",
            "GET, /products",
            "GET, /products/" + ANY_ID,
            "PATCH, /products/" + ANY_ID,
            "POST, /products/" + ANY_ID + "/units",
            "PUT, /products/" + ANY_ID + "/units/" + ANY_ID,
            "DELETE, /products/" + ANY_ID + "/units/" + ANY_ID,
            "PUT, /products/" + ANY_ID + "/prices/" + ANY_ID,
            "POST, /price-types",
            "GET, /price-types",
            "POST, /clients",
            "GET, /clients",
            "GET, /clients/" + ANY_ID,
            "GET, /orders",
            "GET, /orders/" + ANY_ID,
            "PATCH, /orders/" + ANY_ID
    })
    void request_shouldReturn401_whenTokenMissing(HttpMethod method, String uri) {
        var result = mvc.method(method)
                .uri(uri)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @ParameterizedTest
    @MethodSource("invalidTokens")
    void request_shouldReturn401_whenTokenInvalid(String token) {
        var result = mvc.get()
                .uri("/categories")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private static Stream<Arguments> invalidTokens() {
        var issuer = TestTokenIssuer.instance();
        var hourAgo = Date.from(Instant.now().minus(Duration.ofHours(1)));
        var twoHoursAgo = Date.from(Instant.now().minus(Duration.ofHours(2)));
        return Stream.of(
                arguments(named("id token", issuer.token(claims -> claims.claim("token_use", "id")))),
                arguments(named("no token_use", issuer.token(claims -> claims.claim("token_use", null)))),
                arguments(
                        named("foreign issuer", issuer.token(claims -> claims.issuer("http://localhost/other-pool")))),
                arguments(named("expired", issuer.token(claims -> claims
                        .issueTime(twoHoursAgo)
                        .expirationTime(hourAgo)))),
                arguments(named("not a JWT", "not-a-jwt")));
    }
}
