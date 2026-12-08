package com.platform.supply.support;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import java.util.function.UnaryOperator;

public final class TestTokenIssuer {

    public static final String ALLOWED_CLIENT_ID = "supply-test-client";

    private static final String POOL_PATH = "/us-east-1_supplytest";
    private static final String JWKS_PATH = POOL_PATH + "/.well-known/jwks.json";
    private static final Duration TOKEN_LIFETIME = Duration.ofHours(1);

    private static final TestTokenIssuer INSTANCE = new TestTokenIssuer();

    private final RSAKey signingKey;
    private final String issuerUri;

    private TestTokenIssuer() {
        signingKey = generateKey();
        var server = startJwksServer(new JWKSet(signingKey.toPublicJWK()).toString());
        issuerUri = "http://localhost:" + server.getAddress().getPort() + POOL_PATH;
    }

    public static TestTokenIssuer instance() {
        return INSTANCE;
    }

    public String issuerUri() {
        return issuerUri;
    }

    public String validToken() {
        return token(UnaryOperator.identity());
    }

    public String token(UnaryOperator<JWTClaimsSet.Builder> customizer) {
        var now = Instant.now();
        var claims = new JWTClaimsSet
                .Builder()
                .issuer(issuerUri)
                .subject(ALLOWED_CLIENT_ID)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(TOKEN_LIFETIME)))
                .jwtID(UUID.randomUUID().toString())
                .claim("client_id", ALLOWED_CLIENT_ID)
                .claim("token_use", "access")
                .claim("scope", "supply/api");
        return sign(customizer.apply(claims).build());
    }

    private String sign(JWTClaimsSet claims) {
        var header = new JWSHeader
                .Builder(JWSAlgorithm.RS256)
                .keyID(signingKey.getKeyID())
                .build();
        var jwt = new SignedJWT(header, claims);
        try {
            jwt.sign(new RSASSASigner(signingKey));
        } catch (JOSEException e) {
            throw new IllegalStateException("Signing the test token failed", e);
        }
        return jwt.serialize();
    }

    private static RSAKey generateKey() {
        try {
            return new RSAKeyGenerator(2048)
                    .keyUse(KeyUse.SIGNATURE)
                    .keyID(UUID.randomUUID().toString())
                    .generate();
        } catch (JOSEException e) {
            throw new IllegalStateException("Generating the test signing key failed", e);
        }
    }

    private static HttpServer startJwksServer(String jwks) {
        try {
            var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext(JWKS_PATH, exchange -> respond(exchange, jwks));
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException("Starting the JWKS server failed", e);
        }
    }

    private static void respond(HttpExchange exchange, String body) throws IOException {
        var bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
