package com.platform.supply.service.payload;

import com.platform.supply.entities.product.Product;
import com.platform.supply.entities.product.ProductPrice;
import com.platform.supply.entities.product.ProductUnit;
import com.platform.supply.service.format.DecimalStrings;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

public record ProductChangedPayload(
        UUID productId,
        String externalId,
        UUID categoryId,
        String categoryName,
        String name,
        long productVersion,
        List<Unit> units,
        List<Price> prices) {

    public static final String EVENT_TYPE = "ProductChanged";

    public static ProductChangedPayload from(
            Product product, String categoryName, Predicate<UUID> isDefaultPriceType) {
        return new ProductChangedPayload(
                product.getId(),
                product.getExternalId(),
                product.getCategoryId(),
                categoryName,
                product.getName(),
                product.getVersion(),
                product.getUnits()
                        .stream()
                        .map(Unit::from)
                        .toList(),
                product.getPrices()
                        .stream()
                        .map(price -> Price.from(price, isDefaultPriceType.test(price.getPriceTypeId())))
                        .toList());
    }

    public record Unit(UUID unitId, String name, String coefficient, boolean base) {

        public static Unit from(ProductUnit unit) {
            return new Unit(unit.getId(), unit.getName(), DecimalStrings.measure(unit.getCoefficient()), unit.isBase());
        }
    }

    public record Price(UUID priceTypeId, String price, boolean defaultPriceType) {

        public static Price from(ProductPrice price, boolean defaultPriceType) {
            return new Price(
                    price.getPriceTypeId(), DecimalStrings.money(price.getPrice()), defaultPriceType);
        }
    }
}
