package com.platform.supply.service;

import com.platform.supply.domain.PriceTypeRepository;
import com.platform.supply.domain.Product;
import com.platform.supply.domain.ProductPrice;
import com.platform.supply.domain.ProductRepository;
import com.platform.supply.domain.ProductUnit;
import com.platform.supply.service.outbox.OutboxWriter;
import com.platform.supply.service.payload.ProductChangedPayload;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final PriceTypeRepository priceTypeRepository;
    private final OutboxWriter outboxWriter;

    @Transactional
    public <T> T createProduct(NewProduct newProduct, Function<? super Product, T> view) {
        if (productRepository.existsByExternalId(newProduct.externalId())) {
            throw new ResourceConflictException(
                    "Product with external id %s already exists".formatted(newProduct.externalId()));
        }
        var product = new Product(newProduct.externalId(), newProduct.name(), newProduct.active(),
                newProduct.baseUnitName());
        productRepository.save(product);
        recordChange(product);
        return view.apply(product);
    }

    @Transactional(readOnly = true)
    public <T> List<T> listProducts(Function<? super Product, T> view) {
        return productRepository.findAll(Sort.by("createdAt")).stream().<T>map(view).toList();
    }

    @Transactional(readOnly = true)
    public <T> T getProduct(UUID productId, Function<? super Product, T> view) {
        return view.apply(findProduct(productId));
    }

    @Transactional
    public <T> T changeActive(UUID productId, boolean active, Function<? super Product, T> view) {
        var product = productRepository.findForActiveChangeById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", productId));
        if (product.isActive() != active) {
            product.changeActive(active);
            recordChange(product);
        }
        return view.apply(product);
    }

    @Transactional
    public ProductUnit addUnit(UUID productId, UnitDefinition definition) {
        var product = findProductForChange(productId);
        requireUnitNameFree(product, definition.name());
        var unit = product.addUnit(definition.name(), definition.coefficient());
        recordChange(product);
        return unit;
    }

    @Transactional
    public ProductUnit changeUnit(UUID productId, UUID unitId, UnitDefinition definition) {
        var product = findProductForChange(productId);
        var unit = findUnit(product, unitId);
        if (!unit.getName().equals(definition.name())) {
            requireUnitNameFree(product, definition.name());
        }
        requireBaseCoefficientKept(unit, definition.coefficient());
        product.changeUnit(unit, definition.name(), definition.coefficient());
        recordChange(product);
        return unit;
    }

    @Transactional
    public void deleteUnit(UUID productId, UUID unitId) {
        var product = findProductForChange(productId);
        var unit = findUnit(product, unitId);
        if (unit.isBase()) {
            throw new ResourceConflictException("The base unit of product %s cannot be deleted".formatted(productId));
        }
        product.removeUnit(unit);
        recordChange(product);
    }

    @Transactional
    public ProductPrice setPrice(UUID productId, UUID priceTypeId, BigDecimal price) {
        var product = findProductForChange(productId);
        if (!priceTypeRepository.existsById(priceTypeId)) {
            throw new ResourceNotFoundException("Price type", priceTypeId);
        }
        var productPrice = product.setPrice(priceTypeId, price);
        recordChange(product);
        return productPrice;
    }

    private Product findProduct(UUID productId) {
        return productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", productId));
    }

    private Product findProductForChange(UUID productId) {
        return productRepository.findForChangeById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", productId));
    }

    private ProductUnit findUnit(Product product, UUID unitId) {
        return product.findUnit(unitId)
                .orElseThrow(() -> new ResourceNotFoundException("Product unit", unitId));
    }

    private void requireUnitNameFree(Product product, String unitName) {
        if (product.hasUnitNamed(unitName)) {
            throw new ResourceConflictException(
                    "Product %s already has a unit named %s".formatted(product.getId(), unitName));
        }
    }

    private void requireBaseCoefficientKept(ProductUnit unit, BigDecimal coefficient) {
        if (unit.isBase() && coefficient.compareTo(BigDecimal.ONE) != 0) {
            throw new ResourceConflictException("The base unit coefficient must stay 1");
        }
    }

    private void recordChange(Product product) {
        productRepository.flush();
        outboxWriter.append(ProductChangedPayload.EVENT_TYPE, product.getId(), ProductChangedPayload.from(product));
    }
}
