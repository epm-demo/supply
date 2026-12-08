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
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final CategoryMapper categoryMapper;

    @Transactional
    public CategoryDto createCategory(CategoryCreateRequestDto request) {
        if (categoryRepository.existsByExternalId(request.getExternalId())) {
            throw new ResourceConflictException(
                    "Category with external id %s already exists".formatted(request.getExternalId()));
        }
        Optional.ofNullable(request.getParentId())
                .filter(parentId -> !categoryRepository.existsById(parentId))
                .ifPresent(parentId -> {
                    throw new ResourceNotFoundException("Category", parentId);
                });
        var category = categoryRepository.save(
                new Category(request.getExternalId(), request.getName(), Optional.ofNullable(request.getParentId())));
        log.atInfo()
                .addKeyValue("event", LogEvent.CATEGORY_CREATED)
                .addKeyValue("categoryId", category.getId())
                .addKeyValue("externalId", category.getExternalId())
                .log("Category created");
        return categoryMapper.toDto(category);
    }

    @Transactional(readOnly = true)
    public List<CategoryDto> listCategories() {
        return categoryRepository.findAll(Sort.by("name"))
                .stream()
                .map(categoryMapper::toDto)
                .toList();
    }
}
