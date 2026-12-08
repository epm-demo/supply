package com.platform.supply.service.category;

import com.platform.supply.dto.CategoryCreateRequestDto;
import com.platform.supply.dto.CategoryDto;
import com.platform.supply.entities.category.Category;
import com.platform.supply.logging.LogEvent;
import com.platform.supply.repositories.CategoryRepository;
import com.platform.supply.service.exceptions.ResourceConflictException;
import com.platform.supply.service.exceptions.ResourceNotFoundException;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final CategoryMapper categoryMapper;

    public CategoryDto createCategory(CategoryCreateRequestDto request) {
        validate(request);
        var category = categoryRepository.save(toEntity(request));
        logCreated(category);
        return categoryMapper.toDto(category);
    }

    public List<CategoryDto> listCategories() {
        return categoryRepository.findAll(Sort.by("name"))
                .stream()
                .map(categoryMapper::toDto)
                .toList();
    }

    private void validate(CategoryCreateRequestDto request) {
        if (categoryRepository.existsByExternalId(request.getExternalId())) {
            throw new ResourceConflictException(
                    "Category with external id %s already exists".formatted(request.getExternalId()));
        }
        Optional.ofNullable(request.getParentId())
                .filter(parentId -> !categoryRepository.existsById(parentId))
                .ifPresent(parentId -> {
                    throw new ResourceNotFoundException("Category", parentId);
                });
    }

    private Category toEntity(CategoryCreateRequestDto request) {
        return new Category(request.getExternalId(), request.getName(), Optional.ofNullable(request.getParentId()));
    }

    private void logCreated(Category category) {
        log.atInfo()
                .addKeyValue("event", LogEvent.CATEGORY_CREATED)
                .addKeyValue("categoryId", category.getId())
                .addKeyValue("externalId", category.getExternalId())
                .log("Category created");
    }
}
