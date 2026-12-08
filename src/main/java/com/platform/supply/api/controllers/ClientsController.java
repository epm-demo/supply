package com.platform.supply.api.controllers;

import com.platform.supply.api.ClientsApi;
import com.platform.supply.dto.ClientCreateRequestDto;
import com.platform.supply.dto.ClientDto;
import com.platform.supply.service.client.ClientService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ClientsController implements ClientsApi {

    private final ClientService clientService;

    @Override
    public ResponseEntity<ClientDto> createClient(ClientCreateRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(clientService.createClient(request));
    }

    @Override
    public ResponseEntity<List<ClientDto>> listClients() {
        return ResponseEntity.ok(clientService.listClients());
    }

    @Override
    public ResponseEntity<ClientDto> getClient(UUID id) {
        return ResponseEntity.ok(clientService.getClient(id));
    }
}
