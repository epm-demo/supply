package com.platform.supply.entities.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "order_line")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderLine {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Getter(AccessLevel.NONE)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    private PurchaseOrder order;

    @Column(name = "product_id", nullable = false, updatable = false)
    private UUID productId;

    @Column(name = "unit_name", nullable = false, updatable = false)
    private String unitName;

    @Column(name = "coefficient", nullable = false, updatable = false, precision = 19, scale = 6)
    private BigDecimal coefficient;

    @Column(name = "quantity", nullable = false, updatable = false, precision = 19, scale = 6)
    private BigDecimal quantity;

    @Column(name = "unit_price", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal unitPrice;

    OrderLine(PurchaseOrder order, UUID productId, String unitName, BigDecimal coefficient, BigDecimal quantity,
            BigDecimal unitPrice) {
        this.order = order;
        this.productId = productId;
        this.unitName = unitName;
        this.coefficient = coefficient;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
    }
}
