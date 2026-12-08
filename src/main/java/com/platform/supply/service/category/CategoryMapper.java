package com.platform.supply.service.category;

import com.platform.supply.dto.CategoryDto;
import com.platform.supply.entities.category.Category;
import org.springframework.stereotype.Component;

@Component
public class CategoryMapper {

    public CategoryDto toDto(Category category) {
        return new CategoryDto(category.getId(), category.getExternalId(), category.getName(),
                category.getParentId().orElse(null));
    }
}
