package com.platform.supply.entities;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@MappedSuperclass
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class ExternalEntity extends BaseEntity {

    @Column(name = "external_id", nullable = false, updatable = false, unique = true, length = 100)
    private String externalId;

    protected ExternalEntity(String externalId) {
        this.externalId = externalId;
    }
}
