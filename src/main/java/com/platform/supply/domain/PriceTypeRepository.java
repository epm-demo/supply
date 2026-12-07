package com.platform.supply.domain;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PriceTypeRepository extends JpaRepository<PriceType, UUID> {

    boolean existsByExternalId(String externalId);

    boolean existsByIsDefaultTrue();
}
