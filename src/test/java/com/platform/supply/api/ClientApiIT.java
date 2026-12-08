package com.platform.supply.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.support.IntegrationTest;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

class ClientApiIT extends IntegrationTest {

    private static final String CLIENT_CHANGED = "ClientChanged";

    private UUID priceTypeId;

    @BeforeEach
    void seedPriceType() {
        priceTypeId = database.insertPriceType("PT-RETAIL");
    }

    @Test
    void createClient_shouldReturnCreatedClient_whenValid() {
        var result = post(newClient("CL-1", priceTypeId), "/clients");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        var client = body(result);
        assertThat(client.path("externalId").asString()).isEqualTo("CL-1");
        assertThat(client.path("address").asString()).isEqualTo("1 Market street");
        assertThat(client.path("priceTypeId").asString()).isEqualTo(priceTypeId.toString());
    }

    @Test
    void createClient_shouldWriteClientChangedToOutbox_whenValid() {
        var clientId = body(post(newClient("CL-2", priceTypeId), "/clients"))
                .path("id")
                .asString();

        assertThat(database.outboxRows(CLIENT_CHANGED))
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.aggregateId()).hasToString(clientId);
                    var envelope = json(row.payload());
                    assertEnvelope(envelope, CLIENT_CHANGED);
                    var payload = envelope.path("payload");
                    assertThat(payload.path("clientId").asString()).isEqualTo(clientId);
                    assertThat(payload.path("name").asString()).isEqualTo("Corner shop");
                    assertThat(payload.path("email").asString()).isEqualTo("cl-2@example.com");
                    assertThat(payload.path("priceTypeId").asString()).isEqualTo(priceTypeId.toString());
                });
    }

    @Test
    void createClient_shouldReturn404_whenPriceTypeMissing() {
        var result = post(newClient("CL-3", UUID.randomUUID()), "/clients");

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void createClient_shouldNotWriteOutbox_whenPriceTypeMissing() {
        post(newClient("CL-4", UUID.randomUUID()), "/clients");

        assertThat(database.outboxRows()).isEmpty();
    }

    @Test
    void createClient_shouldReturn409_whenExternalIdTaken() {
        post(newClient("CL-5", priceTypeId), "/clients");

        var result = post(newClient("CL-5", priceTypeId), "/clients");

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void createClient_shouldReturn400_whenAddressBlank() {
        var result = post(Map.of("externalId", "CL-6", "name", "Corner shop", "email", "cl6@example.com", "address", "",
                "priceTypeId", priceTypeId.toString()), "/clients");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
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

    @Test
    void createClient_shouldReturn400_whenEmailMissing() {
        var request = new HashMap<>(newClient("CL-10", priceTypeId));
        request.remove("email");

        var result = post(request, "/clients");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(database.countRows("client")).isZero();
    }

    @Test
    void createClient_shouldReturn400_whenEmailFormatInvalid() {
        var request = new HashMap<>(newClient("CL-11", priceTypeId));
        request.put("email", "not-an-email");

        var result = post(request, "/clients");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(database.countRows("client")).isZero();
    }

    @Test
    void createClient_shouldReturn400_whenEmailLongerThan255() {
        var request = new HashMap<>(newClient("CL-12", priceTypeId));
        request.put("email", "a".repeat(250) + "@example.com");

        var result = post(request, "/clients");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(database.countRows("client")).isZero();
    }

    @Test
    void createClient_shouldReturn409ProblemJson_whenEmailUsedByAnotherClient() {
        post(newClient("CL-13", priceTypeId), "/clients");
        var duplicate = new HashMap<>(newClient("CL-14", priceTypeId));
        duplicate.put("email", "cl-13@example.com");

        var result = post(duplicate, "/clients");

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    }

    @Test
    void createClient_shouldStoreNoSecondClientAndNoExtraEvent_whenEmailUsedByAnotherClient() {
        post(newClient("CL-15", priceTypeId), "/clients");
        var duplicate = new HashMap<>(newClient("CL-16", priceTypeId));
        duplicate.put("email", "cl-15@example.com");

        post(duplicate, "/clients");

        assertThat(database.countRows("client")).isEqualTo(1);
        assertThat(database.outboxRows(CLIENT_CHANGED)).hasSize(1);
    }

    @Test
    void createClient_shouldReturnEmail_whenValid() {
        var result = post(newClient("CL-17", priceTypeId), "/clients");

        assertThat(body(result).path("email").asString()).isEqualTo("cl-17@example.com");
    }

    @Test
    void getClient_shouldReturnEmail_whenExists() {
        var clientId = database.insertClient("CL-18", priceTypeId);

        var result = get("/clients/{id}", clientId);

        assertThat(body(result).path("email").asString()).isEqualTo("cl-18@example.com");
    }

    @Test
    void listClients_shouldReturnEmails_whenClientsExist() {
        database.insertClient("CL-19", priceTypeId);
        database.insertClient("CL-20", priceTypeId);

        var clients = body(get("/clients"));

        assertThat(clients.valueStream().map(client -> client.path("email").asString()))
                .containsExactlyInAnyOrder("cl-19@example.com", "cl-20@example.com");
    }

    private static Map<String, Object> newClient(String externalId, UUID priceTypeId) {
        return Map.of("externalId", externalId, "name", "Corner shop", "email", externalId.toLowerCase() + "@example.com",
                "address", "1 Market street",
                "priceTypeId", priceTypeId.toString());
    }
}
