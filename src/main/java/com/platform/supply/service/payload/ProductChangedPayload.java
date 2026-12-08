package com.platform.supply.service.payload;

import com.platform.supply.entities.product.Product;
import com.platform.supply.entities.product.ProductPrice;
import com.platform.supply.entities.product.ProductUnit;
import com.platform.supply.service.format.DecimalStrings;
import java.util.List;
import java.util.UUID;

public record ProductChangedPayload(
        UUID productId,
        String externalId,
        UUID categoryId,
        String categoryName,
        String name,
        boolean active,
        long productVersion,
        List<Unit> units,
        List<Price> prices) {

    public static final String EVENT_TYPE = "ProductChanged";

    public static ProductChangedPayload from(Product product, String categoryName) {
        return new ProductChangedPayload(
                product.getId(),
                product.getExternalId(),
                product.getCategoryId(),
                categoryName,
                product.getName(),
                product.isActive(),
                product.getVersion(),
                product.getUnits()
                        .stream()
                        .map(Unit::from)
                        .toList(),
                product.getPrices()
                        .stream()
                        .map(Price::from)
                        .toList());
    }

    public record Unit(UUID unitId, String name, String coefficient, boolean base) {

        public static Unit from(ProductUnit unit) {
            return new Unit(unit.getId(), unit.getName(), DecimalStrings.measure(unit.getCoefficient()), unit.isBase());
        }
    }

    public record Price(UUID priceTypeId, String price) {

        public static Price from(ProductPrice price) {
            return new Price(price.getPriceTypeId(), DecimalStrings.money(price.getPrice()));
        }
    }
}
