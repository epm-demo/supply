package com.platform.supply.service.product;

import com.platform.supply.dto.ProductCreateRequestDto;
import com.platform.supply.dto.ProductDto;
import com.platform.supply.dto.ProductPriceDto;
import com.platform.supply.dto.ProductPriceRequestDto;
import com.platform.supply.dto.ProductUnitDto;
import com.platform.supply.dto.ProductUnitRequestDto;
import com.platform.supply.dto.ProductUpdateRequestDto;
import com.platform.supply.entities.category.Category;
import com.platform.supply.entities.pricetype.PriceType;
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
import java.util.UUID;
import java.util.function.Predicate;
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
        validate(request);
        var product = productRepository.save(toEntity(request));
        productRepository.flush();
        appendChange(product);
        logCreated(product);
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
        return productMapper.toDto(getProductEntity(productId));
    }

    @Transactional
    public ProductDto updateProduct(UUID productId, ProductUpdateRequestDto request) {
        var product = getProductEntity(productId);
        if (isCategoryChange(product, request.getCategoryId())) {
            getCategory(request.getCategoryId());
            product.changeCategory(request.getCategoryId());
            productRepository.flush();
            recordChange(product);
        }
        return productMapper.toDto(product);
    }

    @Transactional
    public ProductUnitDto addUnit(UUID productId, ProductUnitRequestDto request) {
        var product = getProductForChange(productId);
        requireUnitNameFree(product, request.getName());
        var unit = product.addUnit(request.getName(), new BigDecimal(request.getCoefficient()));
        recordChildChange(product);
        return productMapper.toDto(unit);
    }

    @Transactional
    public ProductUnitDto changeUnit(UUID productId, UUID unitId, ProductUnitRequestDto request) {
        var coefficient = new BigDecimal(request.getCoefficient());
        var product = getProductForChange(productId);
        var unit = getUnit(product, unitId);
        validateChange(product, unit, request.getName(), coefficient);
        product.changeUnit(unit, request.getName(), coefficient);
        recordChildChange(product);
        return productMapper.toDto(unit);
    }

    @Transactional
    public void deleteUnit(UUID productId, UUID unitId) {
        var product = getProductForChange(productId);
        var unit = getUnit(product, unitId);
        requireNotBase(product, unit);
        product.removeUnit(unit);
        recordChildChange(product);
    }

    @Transactional
    public ProductPriceDto setPrice(UUID productId, UUID priceTypeId, ProductPriceRequestDto request) {
        var product = getProductForChange(productId);
        requirePriceTypeExists(priceTypeId);
        var productPrice = product.setPrice(priceTypeId, new BigDecimal(request.getPrice()));
        recordChildChange(product);
        return productMapper.toDto(productPrice);
    }

    private void validate(ProductCreateRequestDto request) {
        if (productRepository.existsByExternalId(request.getExternalId())) {
            throw new ResourceConflictException(
                    "Product with external id %s already exists".formatted(request.getExternalId()));
        }
        getCategory(request.getCategoryId());
    }

    private Product toEntity(ProductCreateRequestDto request) {
        return new Product(request.getExternalId(), request.getCategoryId(), request.getName(),
                request.getBaseUnitName());
    }

    private void validateChange(Product product, ProductUnit unit, String newName, BigDecimal newCoefficient) {
        if (!unit.getName().equals(newName)) {
            requireUnitNameFree(product, newName);
        }
        if (unit.isBase() && newCoefficient.compareTo(BigDecimal.ONE) != 0) {
            throw new ResourceConflictException("The base unit coefficient must stay 1");
        }
    }

    private boolean isCategoryChange(Product product, UUID categoryId) {
        return !categoryId.equals(product.getCategoryId());
    }

    private Category getCategory(UUID categoryId) {
        return categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category", categoryId));
    }

    private Product getProductEntity(UUID productId) {
        return productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", productId));
    }

    private Product getProductForChange(UUID productId) {
        return productRepository.findForChangeById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", productId));
    }

    private ProductUnit getUnit(Product product, UUID unitId) {
        return product.findUnit(unitId)
                .orElseThrow(() -> new ResourceNotFoundException("Product unit", unitId));
    }

    private void requireUnitNameFree(Product product, String unitName) {
        if (product.hasUnitNamed(unitName)) {
            throw new ResourceConflictException(
                    "Product %s already has a unit named %s".formatted(product.getId(), unitName));
        }
    }

    private void requireNotBase(Product product, ProductUnit unit) {
        if (unit.isBase()) {
            throw new ResourceConflictException(
                    "The base unit of product %s cannot be deleted".formatted(product.getId()));
        }
    }

    private void requirePriceTypeExists(UUID priceTypeId) {
        if (!priceTypeRepository.existsById(priceTypeId)) {
            throw new ResourceNotFoundException("Price type", priceTypeId);
        }
    }

    private void recordChildChange(Product product) {
        productRepository.flush();
        recordChange(product);
    }

    private void recordChange(Product product) {
        appendChange(product);
        log.atInfo()
                .addKeyValue("event", LogEvent.PRODUCT_CHANGED)
                .addKeyValue("productId", product.getId())
                .log("Product changed");
    }

    private void appendChange(Product product) {
        var categoryName = getCategory(product.getCategoryId()).getName();
        outboxWriter.append(ProductChangedPayload.EVENT_TYPE,
                ProductChangedPayload.from(product, categoryName, defaultPriceTypePredicate()));
    }

    private Predicate<UUID> defaultPriceTypePredicate() {
        var defaultPriceTypeId = priceTypeRepository.findByIsDefaultTrue().map(PriceType::getId);
        return priceTypeId -> defaultPriceTypeId.filter(priceTypeId::equals).isPresent();
    }

    private void logCreated(Product product) {
        log.atInfo()
                .addKeyValue("event", LogEvent.PRODUCT_CREATED)
                .addKeyValue("productId", product.getId())
                .addKeyValue("externalId", product.getExternalId())
                .log("Product created");
    }
}
