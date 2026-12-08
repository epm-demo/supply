package com.platform.supply.api;

import com.platform.supply.api.model.ClientCreateRequestDto;
import com.platform.supply.api.model.ClientDto;
import com.platform.supply.service.ClientService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class ClientsController implements ClientsApi {

    private final ClientService clientService;
    private final ClientMapper clientMapper;

    @Override
    public ResponseEntity<ClientDto> createClient(ClientCreateRequestDto request) {
        var client = clientService.createClient(clientMapper.toNewClient(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(clientMapper.toDto(client));
    }

    @Override
    public ResponseEntity<List<ClientDto>> listClients() {
        return ResponseEntity.ok(clientService.listClients().stream().map(clientMapper::toDto).toList());
    }

    @Override
    public ResponseEntity<ClientDto> getClient(UUID id) {
        return ResponseEntity.ok(clientMapper.toDto(clientService.getClient(id)));
    }
}
