package com.platform.supply.service.client;

import com.platform.supply.dto.ClientCreateRequestDto;
import com.platform.supply.dto.ClientDto;
import com.platform.supply.entities.client.Client;
import com.platform.supply.logging.LogEvent;
import com.platform.supply.repositories.ClientRepository;
import com.platform.supply.repositories.PriceTypeRepository;
import com.platform.supply.service.exceptions.ResourceConflictException;
import com.platform.supply.service.exceptions.ResourceNotFoundException;
import com.platform.supply.service.outbox.OutboxWriter;
import com.platform.supply.service.payload.ClientChangedPayload;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ClientService {

    private final ClientRepository clientRepository;
    private final PriceTypeRepository priceTypeRepository;
    private final OutboxWriter outboxWriter;
    private final ClientMapper clientMapper;

    @Transactional
    public ClientDto createClient(ClientCreateRequestDto request) {
        validate(request);
        var client = clientRepository.save(toEntity(request));
        outboxWriter.append(ClientChangedPayload.EVENT_TYPE, ClientChangedPayload.from(client));
        logCreated(client);
        return clientMapper.toDto(client);
    }

    public List<ClientDto> listClients() {
        return clientRepository.findAll(Sort.by("name"))
                .stream()
                .map(clientMapper::toDto)
                .toList();
    }

    public ClientDto getClient(UUID clientId) {
        return clientRepository.findById(clientId)
                .map(clientMapper::toDto)
                .orElseThrow(() -> new ResourceNotFoundException("Client", clientId));
    }

    private void validate(ClientCreateRequestDto request) {
        if (clientRepository.existsByExternalId(request.getExternalId())) {
            throw new ResourceConflictException(
                    "Client with external id %s already exists".formatted(request.getExternalId()));
        }
        if (clientRepository.existsByEmail(request.getEmail())) {
            throw new ResourceConflictException(
                    "Client with email %s already exists".formatted(request.getEmail()));
        }
        if (!priceTypeRepository.existsById(request.getPriceTypeId())) {
            throw new ResourceNotFoundException("Price type", request.getPriceTypeId());
        }
    }

    private Client toEntity(ClientCreateRequestDto request) {
        return new Client(request.getExternalId(), request.getName(), request.getEmail(), request.getAddress(),
                request.getPriceTypeId());
    }

    private void logCreated(Client client) {
        log.atInfo()
                .addKeyValue("event", LogEvent.CLIENT_CREATED)
                .addKeyValue("clientId", client.getId())
                .addKeyValue("externalId", client.getExternalId())
                .log("Client created");
    }
}
