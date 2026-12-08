package com.platform.supply.api.controllers;

import com.platform.supply.api.ProductsApi;
import com.platform.supply.dto.ProductCreateRequestDto;
import com.platform.supply.dto.ProductDto;
import com.platform.supply.dto.ProductPriceDto;
import com.platform.supply.dto.ProductPriceRequestDto;
import com.platform.supply.dto.ProductUnitDto;
import com.platform.supply.dto.ProductUnitRequestDto;
import com.platform.supply.dto.ProductUpdateRequestDto;
import com.platform.supply.service.product.ProductService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ProductsController implements ProductsApi {

    private final ProductService productService;

    @Override
    public ResponseEntity<ProductDto> createProduct(ProductCreateRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(productService.createProduct(request));
    }

    @Override
    public ResponseEntity<List<ProductDto>> listProducts() {
        return ResponseEntity.ok(productService.listProducts());
    }

    @Override
    public ResponseEntity<ProductDto> getProduct(UUID id) {
        return ResponseEntity.ok(productService.getProduct(id));
    }

    @Override
    public ResponseEntity<ProductDto> updateProduct(UUID id, ProductUpdateRequestDto request) {
        return ResponseEntity.ok(productService.updateProduct(id, request));
    }

    @Override
    public ResponseEntity<ProductUnitDto> createProductUnit(UUID id, ProductUnitRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(productService.addUnit(id, request));
    }

    @Override
    public ResponseEntity<ProductUnitDto> updateProductUnit(UUID id, UUID unitId, ProductUnitRequestDto request) {
        return ResponseEntity.ok(productService.changeUnit(id, unitId, request));
    }

    @Override
    public ResponseEntity<Void> deleteProductUnit(UUID id, UUID unitId) {
        productService.deleteUnit(id, unitId);
        return ResponseEntity.noContent()
                .build();
    }

    @Override
    public ResponseEntity<ProductPriceDto> setProductPrice(UUID id, UUID priceTypeId,
            ProductPriceRequestDto request) {
        return ResponseEntity.ok(productService.setPrice(id, priceTypeId, request));
    }
}
