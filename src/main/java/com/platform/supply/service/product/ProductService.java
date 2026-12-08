package com.platform.supply.service.product;

import com.platform.supply.dto.ProductCreateRequestDto;
import com.platform.supply.dto.ProductDto;
import com.platform.supply.dto.ProductPriceDto;
import com.platform.supply.dto.ProductPriceRequestDto;
import com.platform.supply.dto.ProductUnitDto;
import com.platform.supply.dto.ProductUnitRequestDto;
import com.platform.supply.dto.ProductUpdateRequestDto;
import com.platform.supply.entities.category.Category;
import com.platform.supply.entities.product.Product;
import com.platform.supply.entities.product.ProductUnit;
import com.platform.supply.logging.LogEvent;
import com.platform.supply.repositories.CategoryRepository;
import com.platform.supply.repositories.PriceTypeRepository;
import com.platform.supply.repositories.ProductRepository;
import com.platform.supply.service.exceptions.ResourceConflictException;
import com.platform.supply.service.exceptions.ResourceNotFoundException;
import com.platform.supply.service.outbox.OutboxWriter;
import com.platform.supply.service.payload.ProductChangedPayload;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final PriceTypeRepository priceTypeRepository;
    private final CategoryRepository categoryRepository;
    private final OutboxWriter outboxWriter;
    private final ProductMapper productMapper;

    @Transactional
    public ProductDto createProduct(ProductCreateRequestDto request) {
        if (productRepository.existsByExternalId(request.getExternalId())) {
            throw new ResourceConflictException(
                    "Product with external id %s already exists".formatted(request.getExternalId()));
        }
        findCategory(request.getCategoryId());
        var product = new Product(request.getExternalId(), request.getCategoryId(), request.getName(),
                !Boolean.FALSE.equals(request.getActive()), request.getBaseUnitName());
        productRepository.save(product);
        appendChange(product);
        log.atInfo()
                .addKeyValue("event", LogEvent.PRODUCT_CREATED)
                .addKeyValue("productId", product.getId())
                .addKeyValue("externalId", product.getExternalId())
                .log("Product created");
        return productMapper.toDto(product);
    }

    @Transactional(readOnly = true)
    public List<ProductDto> listProducts() {
        return productRepository.findAll(Sort.by("createdAt"))
                .stream()
                .map(productMapper::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public ProductDto getProduct(UUID productId) {
        return productMapper.toDto(findProduct(productId));
    }

    @Transactional
    public ProductDto updateProduct(UUID productId, ProductUpdateRequestDto request) {
        var product = productRepository.findForUpdateById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", productId));
        var activeChanged = applyActive(product, Optional.ofNullable(request.getActive()));
        var categoryChanged = applyCategory(product, Optional.ofNullable(request.getCategoryId()));
        if (activeChanged || categoryChanged) {
            recordChange(product);
        }
        return productMapper.toDto(product);
    }

    @Transactional
    public ProductUnitDto addUnit(UUID productId, ProductUnitRequestDto request) {
        var coefficient = new BigDecimal(request.getCoefficient());
        var product = findProductForChange(productId);
        requireUnitNameFree(product, request.getName());
        var unit = product.addUnit(request.getName(), coefficient);
        recordChange(product);
        return productMapper.toDto(unit);
    }

    @Transactional
    public ProductUnitDto changeUnit(UUID productId, UUID unitId, ProductUnitRequestDto request) {
        var coefficient = new BigDecimal(request.getCoefficient());
        var product = findProductForChange(productId);
        var unit = findUnit(product, unitId);
        if (!unit.getName().equals(request.getName())) {
            requireUnitNameFree(product, request.getName());
        }
        requireBaseCoefficientKept(unit, coefficient);
        product.changeUnit(unit, request.getName(), coefficient);
        recordChange(product);
        return productMapper.toDto(unit);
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
    public ProductPriceDto setPrice(UUID productId, UUID priceTypeId, ProductPriceRequestDto request) {
        var price = new BigDecimal(request.getPrice());
        var product = findProductForChange(productId);
        if (!priceTypeRepository.existsById(priceTypeId)) {
            throw new ResourceNotFoundException("Price type", priceTypeId);
        }
        var productPrice = product.setPrice(priceTypeId, price);
        recordChange(product);
        return productMapper.toDto(productPrice);
    }

    private boolean applyActive(Product product, Optional<Boolean> active) {
        if (active.isEmpty() || active.get() == product.isActive()) {
            return false;
        }
        product.changeActive(active.get());
        return true;
    }

    private boolean applyCategory(Product product, Optional<UUID> categoryId) {
        if (categoryId.isEmpty() || categoryId.get().equals(product.getCategoryId())) {
            return false;
        }
        findCategory(categoryId.get());
        product.changeCategory(categoryId.get());
        return true;
    }

    private Category findCategory(UUID categoryId) {
        return categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category", categoryId));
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
        appendChange(product);
        log.atInfo()
                .addKeyValue("event", LogEvent.PRODUCT_CHANGED)
                .addKeyValue("productId", product.getId())
                .log("Product changed");
    }

    private void appendChange(Product product) {
        productRepository.flush();
        var categoryName = findCategory(product.getCategoryId()).getName();
        outboxWriter.append(ProductChangedPayload.EVENT_TYPE, product.getId(),
                ProductChangedPayload.from(product, categoryName));
    }
}
