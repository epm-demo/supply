package com.platform.supply.entities.order;

import com.platform.supply.entities.BaseEntity;
import com.platform.supply.entities.Decimals;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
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
public class OrderLine extends BaseEntity {

    @Getter(AccessLevel.NONE)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    private PurchaseOrder order;

    @Column(name = "product_id", nullable = false, updatable = false)
    private UUID productId;

    @Column(name = "unit_name", nullable = false, updatable = false)
    private String unitName;

    @Column(name = "coefficient", nullable = false, updatable = false, precision = Decimals.QUANTITY_PRECISION, scale = Decimals.QUANTITY_SCALE)
    private BigDecimal coefficient;

    @Column(name = "quantity", nullable = false, updatable = false, precision = Decimals.QUANTITY_PRECISION, scale = Decimals.QUANTITY_SCALE)
    private BigDecimal quantity;

    @Column(name = "unit_price", nullable = false, updatable = false, precision = Decimals.PRICE_PRECISION, scale = Decimals.PRICE_SCALE)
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
