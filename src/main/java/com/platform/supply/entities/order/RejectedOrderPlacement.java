package com.platform.supply.entities.order;

import com.platform.supply.entities.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "rejected_order_placement")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RejectedOrderPlacement extends BaseEntity {

    @Column(name = "source_order_id", nullable = false, updatable = false)
    private String sourceOrderId;

    @Column(name = "client_id", nullable = false, updatable = false)
    private UUID clientId;

    @Column(name = "reason", nullable = false, updatable = false)
    private String reason;

    public RejectedOrderPlacement(String sourceOrderId, UUID clientId, String reason) {
        this.sourceOrderId = sourceOrderId;
        this.clientId = clientId;
        this.reason = reason;
    }
}
