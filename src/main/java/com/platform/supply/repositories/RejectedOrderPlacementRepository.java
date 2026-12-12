package com.platform.supply.repositories;

import com.platform.supply.entities.order.RejectedOrderPlacement;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RejectedOrderPlacementRepository extends JpaRepository<RejectedOrderPlacement, UUID> {

    boolean existsBySourceOrderId(String sourceOrderId);
}
