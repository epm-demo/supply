package com.platform.supply.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.support.IntegrationTest;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
        var result = post(newClient("CL-1", priceTypeId), "/clients");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        var client = body(result);
        assertThat(client.path("externalId").asString()).isEqualTo("CL-1");
        assertThat(client.path("address").asString()).isEqualTo("1 Market street");
        assertThat(client.path("priceTypeId").asString()).isEqualTo(priceTypeId.toString());
    }

    @Test
    void createClient_shouldWriteClientChangedToOutbox_whenValid() {
        var clientId = body(post(newClient("CL-2", priceTypeId), "/clients")).path("id").asString();

        assertThat(database.outboxRows(CLIENT_CHANGED)).singleElement().satisfies(row -> {
            assertThat(row.aggregateId()).hasToString(clientId);
            var envelope = json(row.payload());
            assertEnvelope(envelope, CLIENT_CHANGED);
            var payload = envelope.path("payload");
            assertThat(payload.path("clientId").asString()).isEqualTo(clientId);
            assertThat(payload.path("externalId").asString()).isEqualTo("CL-2");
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
        var result = post(Map.of("externalId", "CL-6", "name", "Corner shop", "address", "",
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

    private static Map<String, Object> newClient(String externalId, UUID priceTypeId) {
        return Map.of("externalId", externalId, "name", "Corner shop", "address", "1 Market street",
                "priceTypeId", priceTypeId.toString());
    }
}
