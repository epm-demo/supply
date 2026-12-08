package com.platform.supply.service.category;

import static com.platform.supply.fixture.EntityFixtures.CATEGORY_ID;
import static com.platform.supply.fixture.EntityFixtures.withId;
import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.entities.category.Category;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CategoryMapperTest {

    private static final UUID PARENT_ID = UUID.fromString("7a1c5e93-2d4b-4f68-8e0a-9b3d6c1f4a52");

    private final CategoryMapper mapper = new CategoryMapper();

    @Test
    void toDto_shouldCarryAllFieldsIncludingParent_whenCategoryHasParent() {
        var category = withId(new Category("CAT-001", "Oils", Optional.of(PARENT_ID)), CATEGORY_ID);

        var dto = mapper.toDto(category);

        assertThat(dto.getId()).isEqualTo(CATEGORY_ID);
        assertThat(dto.getExternalId()).isEqualTo("CAT-001");
        assertThat(dto.getName()).isEqualTo("Oils");
        assertThat(dto.getParentId()).isEqualTo(PARENT_ID);
    }

    @Test
    void toDto_shouldHaveNullParentId_whenCategoryTopLevel() {
        var category = withId(new Category("CAT-001", "Oils", Optional.empty()), CATEGORY_ID);

        var dto = mapper.toDto(category);

        assertThat(dto.getParentId()).isNull();
    }
}
