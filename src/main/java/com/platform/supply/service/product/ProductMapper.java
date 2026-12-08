package com.platform.supply.service.product;

import com.platform.supply.dto.ProductDto;
import com.platform.supply.dto.ProductPriceDto;
import com.platform.supply.dto.ProductUnitDto;
import com.platform.supply.entities.product.Product;
import com.platform.supply.entities.product.ProductPrice;
import com.platform.supply.entities.product.ProductUnit;
import com.platform.supply.service.format.DecimalStrings;
import org.springframework.stereotype.Component;

@Component
public class ProductMapper {

    public ProductDto toDto(Product product) {
        return new ProductDto(
                product.getId(),
                product.getExternalId(),
                product.getCategoryId(),
                product.getName(),
                product.isActive(),
                product.getVersion(),
                product.getUnits()
                        .stream()
                        .map(this::toDto)
                        .toList(),
                product.getPrices()
                        .stream()
                        .map(this::toDto)
                        .toList(),
                product.getCreatedAt(),
                product.getUpdatedAt());
    }

    public ProductUnitDto toDto(ProductUnit unit) {
        return new ProductUnitDto(unit.getId(), unit.getName(), DecimalStrings.measure(unit.getCoefficient()),
                unit.isBase());
    }

    public ProductPriceDto toDto(ProductPrice price) {
        return new ProductPriceDto(price.getPriceTypeId(), DecimalStrings.money(price.getPrice()));
    }
}
