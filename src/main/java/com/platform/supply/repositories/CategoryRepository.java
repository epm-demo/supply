package com.platform.supply.repositories;

import com.platform.supply.entities.category.Category;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    boolean existsByExternalId(String externalId);
}
