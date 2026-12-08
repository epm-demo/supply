package com.platform.supply.api;

import com.platform.supply.api.model.ProductCreateRequestDto;
import com.platform.supply.api.model.ProductDto;
import com.platform.supply.api.model.ProductPriceDto;
import com.platform.supply.api.model.ProductUnitDto;
import com.platform.supply.api.model.ProductUnitRequestDto;
import com.platform.supply.domain.Product;
import com.platform.supply.domain.ProductPrice;
import com.platform.supply.domain.ProductUnit;
import com.platform.supply.service.DecimalStrings;
import com.platform.supply.service.NewProduct;
import com.platform.supply.service.UnitDefinition;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

@Component
class ProductMapper {

    NewProduct toNewProduct(ProductCreateRequestDto request) {
        return new NewProduct(request.getExternalId(), request.getName(), !Boolean.FALSE.equals(request.getActive()),
                request.getBaseUnitName());
    }

    UnitDefinition toUnitDefinition(ProductUnitRequestDto request) {
        return new UnitDefinition(request.getName(), new BigDecimal(request.getCoefficient()));
    }

    ProductDto toDto(Product product) {
        return new ProductDto(
                product.getId(),
                product.getExternalId(),
                product.getName(),
                product.isActive(),
                product.getVersion(),
                product.getUnits().stream().map(this::toDto).toList(),
                product.getPrices().stream().map(this::toDto).toList(),
                product.getCreatedAt(),
                product.getUpdatedAt());
    }

    ProductUnitDto toDto(ProductUnit unit) {
        return new ProductUnitDto(unit.getId(), unit.getName(), DecimalStrings.measure(unit.getCoefficient()),
                unit.isBase());
    }

    ProductPriceDto toDto(ProductPrice price) {
        return new ProductPriceDto(price.getPriceTypeId(), DecimalStrings.money(price.getPrice()));
    }
}
