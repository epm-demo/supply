package com.platform.supply.entities.category;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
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
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "external_id", nullable = false, updatable = false)
    private String externalId;

    @Column(name = "name", nullable = false, updatable = false)
    private String name;

    @Getter(AccessLevel.NONE)
    @Column(name = "parent_id", updatable = false)
    private UUID parentId;

    public Category(String externalId, String name, Optional<UUID> parentId) {
        this.externalId = externalId;
        this.name = name;
        this.parentId = parentId.orElse(null);
    }

    public Optional<UUID> getParentId() {
        return Optional.ofNullable(parentId);
    }
}
