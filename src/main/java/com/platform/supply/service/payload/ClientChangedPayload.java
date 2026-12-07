package com.platform.supply.service.payload;

import com.platform.supply.domain.Client;
import java.util.UUID;

public record ClientChangedPayload(UUID clientId, String externalId, UUID priceTypeId) {

    public static final String EVENT_TYPE = "ClientChanged";

    public static ClientChangedPayload from(Client client) {
        return new ClientChangedPayload(client.getId(), client.getExternalId(), client.getPriceTypeId());
    }
}
