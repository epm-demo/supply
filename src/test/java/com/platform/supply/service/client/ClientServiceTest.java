package com.platform.supply.service.client;

import static com.platform.supply.fixture.EntityFixtures.persistedClient;
import static com.platform.supply.fixture.EntityFixtures.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.platform.supply.dto.ClientCreateRequestDto;
import com.platform.supply.dto.ClientDto;
import com.platform.supply.entities.client.Client;
import com.platform.supply.repositories.ClientRepository;
import com.platform.supply.repositories.PriceTypeRepository;
import com.platform.supply.service.exceptions.ResourceConflictException;
import com.platform.supply.service.exceptions.ResourceNotFoundException;
import com.platform.supply.service.outbox.OutboxWriter;
import com.platform.supply.service.payload.ClientChangedPayload;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
class ClientServiceTest {

    private static final UUID CLIENT_ID = UUID.fromString("5d2b7e64-0c1f-4a8e-b3f9-7a6c2e9d1b40");
    private static final UUID PRICE_TYPE_ID = UUID.fromString("9f1e3a27-4b6d-4c5e-8a10-3e7f2d6b9c88");
    private static final String EXTERNAL_ID = "CL-00042";
    private static final ClientCreateRequestDto NEW_CLIENT = new ClientCreateRequestDto(EXTERNAL_ID, "Corner store",
            "shop@example.com", "Main street 1", PRICE_TYPE_ID);

    @Mock
    private ClientRepository clientRepository;

    @Mock
    private PriceTypeRepository priceTypeRepository;

    @Mock
    private OutboxWriter outboxWriter;

    @Spy
    private ClientMapper clientMapper = new ClientMapper();

    @InjectMocks
    private ClientService clientService;

    @Captor
    private ArgumentCaptor<Object> payloadCaptor;

    @Test
    void createClient_shouldThrowConflict_whenExternalIdAlreadyExists() {
        when(clientRepository.existsByExternalId(EXTERNAL_ID)).thenReturn(true);

        assertThatThrownBy(() -> clientService.createClient(NEW_CLIENT))
                .isInstanceOf(ResourceConflictException.class)
                .hasMessageContaining(EXTERNAL_ID);
        verify(clientRepository, never()).save(any());
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void createClient_shouldThrowConflict_whenEmailAlreadyExists() {
        when(clientRepository.existsByExternalId(EXTERNAL_ID)).thenReturn(false);
        when(clientRepository.existsByEmail("shop@example.com")).thenReturn(true);

        assertThatThrownBy(() -> clientService.createClient(NEW_CLIENT))
                .isInstanceOf(ResourceConflictException.class)
                .hasMessageContaining("shop@example.com");
        verify(clientRepository, never()).save(any());
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void createClient_shouldPropagateIntegrityViolation_whenInsertHitsUniqueConstraintAfterCheck() {
        when(clientRepository.existsByExternalId(EXTERNAL_ID)).thenReturn(false);
        when(priceTypeRepository.existsById(PRICE_TYPE_ID)).thenReturn(true);
        when(clientRepository.save(any(Client.class))).thenThrow(new DataIntegrityViolationException("uq_client_email"));

        assertThatThrownBy(() -> clientService.createClient(NEW_CLIENT))
                .isInstanceOf(DataIntegrityViolationException.class);
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void createClient_shouldThrowNotFound_whenPriceTypeMissing() {
        when(clientRepository.existsByExternalId(EXTERNAL_ID)).thenReturn(false);
        when(priceTypeRepository.existsById(PRICE_TYPE_ID)).thenReturn(false);

        assertThatThrownBy(() -> clientService.createClient(NEW_CLIENT))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(PRICE_TYPE_ID.toString());
        verify(clientRepository, never()).save(any());
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void createClient_shouldSaveClientWithRequestedFields_whenValid() {
        givenValidNewClient();

        var created = clientService.createClient(NEW_CLIENT);

        assertThat(created.getId()).isEqualTo(CLIENT_ID);
        assertThat(created.getExternalId()).isEqualTo(EXTERNAL_ID);
        assertThat(created.getName()).isEqualTo("Corner store");
        assertThat(created.getEmail()).isEqualTo("shop@example.com");
        assertThat(created.getAddress()).isEqualTo("Main street 1");
        assertThat(created.getPriceTypeId()).isEqualTo(PRICE_TYPE_ID);
    }

    @Test
    void createClient_shouldAppendClientChanged_whenClientCreated() {
        givenValidNewClient();

        clientService.createClient(NEW_CLIENT);

        verify(outboxWriter).append(eq(ClientChangedPayload.EVENT_TYPE), eq(CLIENT_ID), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue()).isEqualTo(new ClientChangedPayload(CLIENT_ID, "Corner store", "shop@example.com", PRICE_TYPE_ID));
    }

    @Test
    void listClients_shouldReturnClientsSortedByName_whenCalled() {
        var clients = List.of(persistedClient(CLIENT_ID, PRICE_TYPE_ID));
        when(clientRepository.findAll(Sort.by("name"))).thenReturn(clients);

        var listed = clientService.listClients();

        assertThat(listed)
                .extracting(ClientDto::getId, ClientDto::getExternalId)
                .containsExactly(tuple(CLIENT_ID, clients.getFirst().getExternalId()));
    }

    @Test
    void getClient_shouldReturnClient_whenClientExists() {
        var client = persistedClient(CLIENT_ID, PRICE_TYPE_ID);
        when(clientRepository.findById(CLIENT_ID)).thenReturn(Optional.of(client));

        var found = clientService.getClient(CLIENT_ID);

        assertThat(found.getId()).isEqualTo(CLIENT_ID);
        assertThat(found.getExternalId()).isEqualTo(client.getExternalId());
        assertThat(found.getEmail()).isEqualTo(client.getEmail());
    }

    @Test
    void getClient_shouldThrowNotFound_whenClientMissing() {
        when(clientRepository.findById(CLIENT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> clientService.getClient(CLIENT_ID))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(CLIENT_ID.toString());
    }

    private static Client persisted(Client client) {
        return withId(client, CLIENT_ID);
    }

    private void givenValidNewClient() {
        when(clientRepository.existsByExternalId(EXTERNAL_ID)).thenReturn(false);
        when(priceTypeRepository.existsById(PRICE_TYPE_ID)).thenReturn(true);
        when(clientRepository.save(any(Client.class)))
                .thenAnswer(invocation -> persisted(invocation.<Client>getArgument(0)));
    }
}
