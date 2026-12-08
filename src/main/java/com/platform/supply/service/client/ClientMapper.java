package com.platform.supply.service.client;

import com.platform.supply.dto.ClientDto;
import com.platform.supply.entities.client.Client;
import org.springframework.stereotype.Component;

@Component
public class ClientMapper {

    public ClientDto toDto(Client client) {
        return new ClientDto(client.getId(), client.getExternalId(), client.getName(), client.getEmail(),
                client.getAddress(), client.getPriceTypeId());
    }
}
