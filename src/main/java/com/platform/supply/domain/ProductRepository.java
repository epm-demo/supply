package com.platform.supply.domain;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface ProductRepository extends JpaRepository<Product, UUID> {

    boolean existsByExternalId(String externalId);

    @Lock(LockModeType.PESSIMISTIC_FORCE_INCREMENT)
    Optional<Product> findForChangeById(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Product> findForActiveChangeById(UUID id);
}
