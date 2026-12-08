package com.platform.supply.entities.pricetype;

import com.platform.supply.entities.ExternalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "price_type")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PriceType extends ExternalEntity {

    @Column(name = "name", nullable = false, updatable = false)
    private String name;

    @Column(name = "is_default", nullable = false, updatable = false)
    private boolean isDefault;

    public PriceType(String externalId, String name, boolean isDefault) {
        super(externalId);
        this.name = name;
        this.isDefault = isDefault;
    }
}
