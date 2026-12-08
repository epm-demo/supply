package com.platform.supply.entities.order;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "purchase_order")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PurchaseOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "source_order_id", nullable = false, updatable = false)
    private String sourceOrderId;

    @Column(name = "client_id", nullable = false, updatable = false)
    private UUID clientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private OrderStatus status;

    @Getter(AccessLevel.NONE)
    @Column(name = "reject_reason")
    private String rejectReason;

    @Column(name = "currency", nullable = false, updatable = false)
    private String currency;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Getter(AccessLevel.NONE)
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderLine> lines = new ArrayList<>();

    public PurchaseOrder(String sourceOrderId, UUID clientId, String currency) {
        this.sourceOrderId = sourceOrderId;
        this.clientId = clientId;
        this.currency = currency;
        this.status = OrderStatus.PENDING;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    public Optional<String> getRejectReason() {
        return Optional.ofNullable(rejectReason);
    }

    public List<OrderLine> getLines() {
        return Collections.unmodifiableList(lines);
    }

    public boolean isPending() {
        return status == OrderStatus.PENDING;
    }

    public void addLine(UUID productId, String unitName, BigDecimal coefficient, BigDecimal quantity,
            BigDecimal unitPrice) {
        lines.add(new OrderLine(this, productId, unitName, coefficient, quantity, unitPrice));
    }

    public void accept() {
        changeStatus(OrderStatus.ACCEPTED);
    }

    public void reject() {
        changeStatus(OrderStatus.REJECTED);
    }

    public void reject(String reason) {
        rejectReason = reason;
        changeStatus(OrderStatus.REJECTED);
    }

    private void changeStatus(OrderStatus newStatus) {
        status = newStatus;
        updatedAt = Instant.now();
    }
}
