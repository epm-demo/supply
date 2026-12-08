package com.platform.supply.service.category;

import static com.platform.supply.fixture.EntityFixtures.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.supply.dto.CategoryCreateRequestDto;
import com.platform.supply.dto.CategoryDto;
import com.platform.supply.entities.category.Category;
import com.platform.supply.repositories.CategoryRepository;
import com.platform.supply.service.exceptions.ResourceConflictException;
import com.platform.supply.service.exceptions.ResourceNotFoundException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    private static final UUID CATEGORY_ID = UUID.fromString("c2d84a17-6e3b-4f59-9a0d-1b7e5c3f8a26");
    private static final UUID PARENT_ID = UUID.fromString("7a1c5e93-2d4b-4f68-8e0a-9b3d6c1f4a52");
    private static final String EXTERNAL_ID = "CAT-001";
    private static final String NAME = "Oils and fats";
    private static final CategoryCreateRequestDto TOP_LEVEL = new CategoryCreateRequestDto(EXTERNAL_ID, NAME);
    private static final CategoryCreateRequestDto CHILD = new CategoryCreateRequestDto(EXTERNAL_ID, NAME)
            .parentId(PARENT_ID);

    @Mock
    private CategoryRepository categoryRepository;

    @Spy
    private CategoryMapper categoryMapper = new CategoryMapper();

    @InjectMocks
    private CategoryService categoryService;

    @Test
    void createCategory_shouldThrowConflict_whenExternalIdAlreadyExists() {
        when(categoryRepository.existsByExternalId(EXTERNAL_ID)).thenReturn(true);

        assertThatThrownBy(() -> categoryService.createCategory(TOP_LEVEL))
                .isInstanceOf(ResourceConflictException.class)
                .hasMessageContaining(EXTERNAL_ID);
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void createCategory_shouldThrowNotFound_whenParentMissing() {
        when(categoryRepository.existsByExternalId(EXTERNAL_ID)).thenReturn(false);
        when(categoryRepository.existsById(PARENT_ID)).thenReturn(false);

        assertThatThrownBy(() -> categoryService.createCategory(CHILD))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(PARENT_ID.toString());
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void createCategory_shouldSaveTopLevelCategoryWithoutParent_whenParentOmitted() {
        givenSaveAssignsId();

        var created = categoryService.createCategory(TOP_LEVEL);

        assertThat(created.getId()).isEqualTo(CATEGORY_ID);
        assertThat(created.getExternalId()).isEqualTo(EXTERNAL_ID);
        assertThat(created.getName()).isEqualTo(NAME);
        assertThat(created.getParentId()).isNull();
        verify(categoryRepository, never()).existsById(any());
    }

    @Test
    void createCategory_shouldSaveChildCategoryWithParent_whenParentExists() {
        when(categoryRepository.existsById(PARENT_ID)).thenReturn(true);
        givenSaveAssignsId();

        var created = categoryService.createCategory(CHILD);

        assertThat(created.getParentId()).isEqualTo(PARENT_ID);
    }

    @Test
    void listCategories_shouldReturnCategoriesSortedByName_whenCalled() {
        var categories = List.of(withId(new Category(EXTERNAL_ID, NAME, Optional.empty()), CATEGORY_ID));
        when(categoryRepository.findAll(Sort.by("name"))).thenReturn(categories);

        var listed = categoryService.listCategories();

        assertThat(listed)
                .extracting(CategoryDto::getId, CategoryDto::getExternalId, CategoryDto::getName)
                .containsExactly(tuple(CATEGORY_ID, EXTERNAL_ID, NAME));
    }

    @Test
    void listCategories_shouldReturnEmptyList_whenNoCategoriesExist() {
        when(categoryRepository.findAll(Sort.by("name"))).thenReturn(List.of());

        assertThat(categoryService.listCategories()).isEmpty();
    }

    private void givenSaveAssignsId() {
        when(categoryRepository.existsByExternalId(EXTERNAL_ID)).thenReturn(false);
        when(categoryRepository.save(any(Category.class)))
                .thenAnswer(invocation -> withId(invocation.<Category>getArgument(0), CATEGORY_ID));
    }
}
