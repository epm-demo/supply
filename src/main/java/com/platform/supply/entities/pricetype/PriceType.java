package com.platform.supply.entities.pricetype;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "price_type")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PriceType {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "external_id", nullable = false, updatable = false)
    private String externalId;

    @Column(name = "name", nullable = false, updatable = false)
    private String name;

    @Column(name = "is_default", nullable = false, updatable = false)
    private boolean isDefault;

    public PriceType(String externalId, String name, boolean isDefault) {
        this.externalId = externalId;
        this.name = name;
        this.isDefault = isDefault;
    }
}
