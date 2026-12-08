package com.platform.supply.service.payload;

import com.platform.supply.entities.client.Client;
import java.util.UUID;

public record ClientChangedPayload(UUID clientId, String name, String email, UUID priceTypeId) {

    public static final String EVENT_TYPE = "ClientChanged";

    public static ClientChangedPayload from(Client client) {
        return new ClientChangedPayload(client.getId(), client.getName(), client.getEmail(),
                client.getPriceTypeId());
    }
}
