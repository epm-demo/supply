package com.platform.supply.entities.category;

import com.platform.supply.entities.ExternalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.Optional;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "category")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Category extends ExternalEntity {

    @Column(name = "name", nullable = false, updatable = false)
    private String name;

    @Getter(AccessLevel.NONE)
    @Column(name = "parent_id", updatable = false)
    private UUID parentId;

    public Category(String externalId, String name, Optional<UUID> parentId) {
        super(externalId);
        this.name = name;
        this.parentId = parentId.orElse(null);
    }

    public Optional<UUID> getParentId() {
        return Optional.ofNullable(parentId);
    }
}
