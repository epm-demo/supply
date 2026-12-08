package com.platform.supply.entities.product;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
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
import org.hibernate.annotations.OptimisticLock;

@Entity
@Table(name = "product")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "external_id", nullable = false, updatable = false)
    private String externalId;

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    @Column(name = "name", nullable = false, updatable = false)
    private String name;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @OptimisticLock(excluded = true)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Getter(AccessLevel.NONE)
    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ProductUnit> units = new ArrayList<>();

    @Getter(AccessLevel.NONE)
    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ProductPrice> prices = new ArrayList<>();

    public Product(String externalId, UUID categoryId, String name, boolean active, String baseUnitName) {
        this.externalId = externalId;
        this.categoryId = categoryId;
        this.name = name;
        this.active = active;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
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

    public void changeActive(boolean active) {
        this.active = active;
        registerChange();
    }

    public void changeCategory(UUID categoryId) {
        this.categoryId = categoryId;
        registerChange();
    }

    public ProductUnit addUnit(String unitName, BigDecimal coefficient) {
        var unit = new ProductUnit(this, unitName, coefficient, false);
        units.add(unit);
        registerChange();
        return unit;
    }

    public void changeUnit(ProductUnit unit, String unitName, BigDecimal coefficient) {
        unit.change(unitName, coefficient);
        registerChange();
    }

    public void removeUnit(ProductUnit unit) {
        units.remove(unit);
        registerChange();
    }

    public ProductPrice setPrice(UUID priceTypeId, BigDecimal price) {
        var productPrice = findPrice(priceTypeId).orElseGet(() -> addPrice(priceTypeId));
        productPrice.changePrice(price);
        registerChange();
        return productPrice;
    }

    private ProductPrice addPrice(UUID priceTypeId) {
        var productPrice = new ProductPrice(this, priceTypeId);
        prices.add(productPrice);
        return productPrice;
    }

    private void registerChange() {
        updatedAt = Instant.now();
    }
}
