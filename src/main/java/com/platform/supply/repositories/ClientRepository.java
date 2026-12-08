package com.platform.supply.repositories;

import com.platform.supply.entities.client.Client;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClientRepository extends JpaRepository<Client, UUID> {

    boolean existsByExternalId(String externalId);

    boolean existsByEmail(String email);
}
