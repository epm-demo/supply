package com.platform.supply.api;

import com.platform.supply.api.model.ClientCreateRequestDto;
import com.platform.supply.api.model.ClientDto;
import com.platform.supply.domain.Client;
import com.platform.supply.service.NewClient;
import org.springframework.stereotype.Component;

@Component
class ClientMapper {

    NewClient toNewClient(ClientCreateRequestDto request) {
        return new NewClient(request.getExternalId(), request.getName(), request.getEmail(),
                request.getAddress(), request.getPriceTypeId());
    }

    ClientDto toDto(Client client) {
        return new ClientDto(client.getId(), client.getExternalId(), client.getName(), client.getEmail(),
                client.getAddress(), client.getPriceTypeId());
    }
}
