package com.platform.supply.service;

import com.platform.supply.domain.Client;
import com.platform.supply.domain.ClientRepository;
import com.platform.supply.domain.PriceTypeRepository;
import com.platform.supply.service.outbox.OutboxWriter;
import com.platform.supply.service.payload.ClientChangedPayload;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ClientService {

    private final ClientRepository clientRepository;
    private final PriceTypeRepository priceTypeRepository;
    private final OutboxWriter outboxWriter;

    @Transactional
    public Client createClient(NewClient newClient) {
        if (clientRepository.existsByExternalId(newClient.externalId())) {
            throw new ResourceConflictException(
                    "Client with external id %s already exists".formatted(newClient.externalId()));
        }
        if (clientRepository.existsByEmail(newClient.email())) {
            throw new ResourceConflictException(
                    "Client with email %s already exists".formatted(newClient.email()));
        }
        if (!priceTypeRepository.existsById(newClient.priceTypeId())) {
            throw new ResourceNotFoundException("Price type", newClient.priceTypeId());
        }
        var client = clientRepository.save(
                new Client(newClient.externalId(), newClient.name(), newClient.email(), newClient.address(),
                        newClient.priceTypeId()));
        outboxWriter.append(ClientChangedPayload.EVENT_TYPE, client.getId(), ClientChangedPayload.from(client));
        return client;
    }

    @Transactional(readOnly = true)
    public List<Client> listClients() {
        return clientRepository.findAll(Sort.by("name"));
    }

    @Transactional(readOnly = true)
    public Client getClient(UUID clientId) {
        return clientRepository.findById(clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Client", clientId));
    }
}
