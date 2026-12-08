package com.platform.supply.repositories;

import com.platform.supply.entities.order.PurchaseOrder;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface PurchaseOrderRepository
        extends
            JpaRepository<PurchaseOrder, UUID>,
            JpaSpecificationExecutor<PurchaseOrder> {

    boolean existsBySourceOrderId(String sourceOrderId);
}
