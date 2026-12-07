package com.platform.supply.api;

import com.platform.supply.api.model.ProductCreateRequestDto;
import com.platform.supply.api.model.ProductDto;
import com.platform.supply.api.model.ProductPriceDto;
import com.platform.supply.api.model.ProductPriceRequestDto;
import com.platform.supply.api.model.ProductUnitDto;
import com.platform.supply.api.model.ProductUnitRequestDto;
import com.platform.supply.api.model.ProductUpdateRequestDto;
import com.platform.supply.service.ProductService;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class ProductsController implements ProductsApi {

    private final ProductService productService;
    private final ProductMapper productMapper;

    @Override
    public ResponseEntity<ProductDto> createProduct(ProductCreateRequestDto request) {
        var product = productService.createProduct(productMapper.toNewProduct(request), productMapper::toDto);
        return ResponseEntity.status(HttpStatus.CREATED).body(product);
    }

    @Override
    public ResponseEntity<List<ProductDto>> listProducts() {
        return ResponseEntity.ok(productService.listProducts(productMapper::toDto));
    }

    @Override
    public ResponseEntity<ProductDto> getProduct(UUID id) {
        return ResponseEntity.ok(productService.getProduct(id, productMapper::toDto));
    }

    @Override
    public ResponseEntity<ProductDto> updateProduct(UUID id, ProductUpdateRequestDto request) {
        return ResponseEntity.ok(productService.changeActive(id, request.getActive(), productMapper::toDto));
    }

    @Override
    public ResponseEntity<ProductUnitDto> createProductUnit(UUID id, ProductUnitRequestDto request) {
        var unit = productService.addUnit(id, productMapper.toUnitDefinition(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(productMapper.toDto(unit));
    }

    @Override
    public ResponseEntity<ProductUnitDto> updateProductUnit(UUID id, UUID unitId, ProductUnitRequestDto request) {
        var unit = productService.changeUnit(id, unitId, productMapper.toUnitDefinition(request));
        return ResponseEntity.ok(productMapper.toDto(unit));
    }

    @Override
    public ResponseEntity<Void> deleteProductUnit(UUID id, UUID unitId) {
        productService.deleteUnit(id, unitId);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<ProductPriceDto> setProductPrice(UUID id, UUID priceTypeId,
            ProductPriceRequestDto request) {
        var price = productService.setPrice(id, priceTypeId, new BigDecimal(request.getPrice()));
        return ResponseEntity.ok(productMapper.toDto(price));
    }
}
