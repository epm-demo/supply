package com.platform.supply.repositories;

import com.platform.supply.entities.pricetype.PriceType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PriceTypeRepository extends JpaRepository<PriceType, UUID> {

    boolean existsByExternalId(String externalId);

    boolean existsByIsDefaultTrue();

    Optional<PriceType> findByIsDefaultTrue();
}
