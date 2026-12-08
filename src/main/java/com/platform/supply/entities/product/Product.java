package com.platform.supply.entities.product;

import com.platform.supply.entities.ExternalEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "product")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product extends ExternalEntity {

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    @Column(name = "name", nullable = false, updatable = false)
    private String name;

    @Getter(AccessLevel.NONE)
    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ProductUnit> units = new ArrayList<>();

    @Getter(AccessLevel.NONE)
    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ProductPrice> prices = new ArrayList<>();

    public Product(String externalId, UUID categoryId, String name, String baseUnitName) {
        super(externalId);
        this.categoryId = categoryId;
        this.name = name;
        units.add(new ProductUnit(this, baseUnitName, BigDecimal.ONE, true));
    }

    public List<ProductUnit> getUnits() {
        return Collections.unmodifiableList(units);
    }

    public List<ProductPrice> getPrices() {
        return Collections.unmodifiableList(prices);
    }

    public Optional<ProductUnit> findUnit(UUID unitId) {
        return units.stream()
                .filter(unit -> unitId.equals(unit.getId()))
                .findFirst();
    }

    public Optional<ProductPrice> findPrice(UUID priceTypeId) {
        return prices.stream()
                .filter(price -> price.hasPriceType(priceTypeId))
                .findFirst();
    }

    public boolean hasUnitNamed(String unitName) {
        return units.stream()
                .anyMatch(unit -> unit.getName().equals(unitName));
    }

    public void changeCategory(UUID categoryId) {
        this.categoryId = categoryId;
    }

    public ProductUnit addUnit(String unitName, BigDecimal coefficient) {
        var unit = new ProductUnit(this, unitName, coefficient, false);
        units.add(unit);
        return unit;
    }

    public void changeUnit(ProductUnit unit, String unitName, BigDecimal coefficient) {
        unit.change(unitName, coefficient);
    }

    public void removeUnit(ProductUnit unit) {
        units.remove(unit);
    }

    public ProductPrice setPrice(UUID priceTypeId, BigDecimal price) {
        var productPrice = findPrice(priceTypeId).orElseGet(() -> addPrice(priceTypeId));
        productPrice.changePrice(price);
        return productPrice;
    }

    private ProductPrice addPrice(UUID priceTypeId) {
        var productPrice = new ProductPrice(this, priceTypeId);
        prices.add(productPrice);
        return productPrice;
    }
}
