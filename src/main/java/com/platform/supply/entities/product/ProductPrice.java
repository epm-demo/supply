package com.platform.supply.entities.product;

import com.platform.supply.entities.Decimals;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "product_price")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductPrice {

    @Getter(AccessLevel.NONE)
    @EmbeddedId
    private ProductPriceId id;

    @Getter(AccessLevel.NONE)
    @MapsId("productId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Column(name = "price", nullable = false, precision = Decimals.PRICE_PRECISION, scale = Decimals.PRICE_SCALE)
    private BigDecimal price;

    ProductPrice(Product product, UUID priceTypeId) {
        this.id = new ProductPriceId(priceTypeId);
        this.product = product;
    }

    public UUID getPriceTypeId() {
        return id.getPriceTypeId();
    }

    boolean hasPriceType(UUID priceTypeId) {
        return id.getPriceTypeId().equals(priceTypeId);
    }

    void changePrice(BigDecimal price) {
        this.price = price;
    }
}
