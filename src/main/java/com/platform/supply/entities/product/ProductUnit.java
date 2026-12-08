package com.platform.supply.entities.product;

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
@Table(name = "product_unit")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductUnit extends BaseEntity {

    @Getter(AccessLevel.NONE)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "coefficient", nullable = false, precision = Decimals.QUANTITY_PRECISION, scale = Decimals.QUANTITY_SCALE)
    private BigDecimal coefficient;

    @Column(name = "is_base", nullable = false, updatable = false)
    private boolean isBase;

    ProductUnit(Product product, String name, BigDecimal coefficient, boolean isBase) {
        this.product = product;
        this.name = name;
        this.coefficient = coefficient;
        this.isBase = isBase;
    }

    void change(String name, BigDecimal coefficient) {
        this.name = name;
        this.coefficient = coefficient;
    }
}
