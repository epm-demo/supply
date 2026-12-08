package com.platform.supply.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.platform.supply.support.IntegrationTest;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;

class ClientApiIT extends IntegrationTest {

    private static final String CLIENT_CHANGED = "ClientChanged";

    private UUID priceTypeId;

    @BeforeEach
    void seedPriceType() {
        priceTypeId = database.insertPriceType("PT-RETAIL");
    }

    @Test
    void createClient_shouldReturnCreatedClient_whenValid() {
        var result = post(newClient("CL-1"), "/clients");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        var client = body(result);
        assertThat(client.path("externalId").asString()).isEqualTo("CL-1");
        assertThat(client.path("email").asString()).isEqualTo("cl-1@example.com");
        assertThat(client.path("address").asString()).isEqualTo("1 Market street");
        assertThat(client.path("priceTypeId").asString()).isEqualTo(priceTypeId.toString());
    }

    @Test
    void createClient_shouldWriteClientChanged_whenValid() {
        var clientId = body(post(newClient("CL-2"), "/clients"))
                .path("id")
                .asString();

        assertThat(database.outboxRows(CLIENT_CHANGED))
                .singleElement()
                .satisfies(row -> assertThat(json(row.payload()).path("payload").path("clientId").asString())
                        .isEqualTo(clientId));
    }

    @ParameterizedTest
    @MethodSource("invalidFields")
    void createClient_shouldReturn400AndStoreNothing_whenFieldInvalid(String field, String value) {
        var request = new HashMap<>(newClient("CL-3"));
        request.put(field, value);

        var result = post(request, "/clients");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(database.countRows("client")).isZero();
    }

    @Test
    void createClient_shouldReturn404AndWriteNoEvent_whenPriceTypeMissing() {
        var request = new HashMap<>(newClient("CL-4"));
        request.put("priceTypeId", UUID.randomUUID().toString());

        var result = post(request, "/clients");

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(database.outboxRows()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"externalId", "email"})
    void createClient_shouldReturn409AndWriteNoEvent_whenUniqueFieldTaken(String field) {
        var first = newClient("CL-5");
        post(first, "/clients");
        var duplicate = new HashMap<>(newClient("CL-6"));
        duplicate.put(field, first.get(field));

        var result = post(duplicate, "/clients");

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(database.countRows("client")).isEqualTo(1);
        assertThat(database.outboxRows(CLIENT_CHANGED)).hasSize(1);
    }

    @Test
    void getClient_shouldReturnClient_whenExists() {
        var clientId = database.insertClient("CL-7", priceTypeId);

        var result = get("/clients/{id}", clientId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result).path("externalId").asString()).isEqualTo("CL-7");
    }

    @Test
    void getClient_shouldReturn404_whenClientMissing() {
        var result = get("/clients/{id}", UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void listClients_shouldReturnAllClients_whenClientsExist() {
        database.insertClient("CL-8", priceTypeId);
        database.insertClient("CL-9", priceTypeId);

        var clients = body(get("/clients"));

        assertThat(clients.valueStream().map(client -> client.path("externalId").asString()))
                .containsExactlyInAnyOrder("CL-8", "CL-9");
    }

    private static Stream<Arguments> invalidFields() {
        return Stream.of(
                arguments("externalId", null),
                arguments("name", null),
                arguments("email", null),
                arguments("email", "not-an-email"),
                arguments("email", "a".repeat(250) + "@example.com"),
                arguments("address", ""),
                arguments("priceTypeId", null));
    }

    private Map<String, Object> newClient(String externalId) {
        return Map.of("externalId", externalId, "name", "Corner shop", "email",
                externalId.toLowerCase() + "@example.com",
                "address", "1 Market street", "priceTypeId", priceTypeId.toString());
    }
}
