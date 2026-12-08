package com.platform.supply.entities.client;

import com.platform.supply.entities.ExternalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Email;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "client")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Client extends ExternalEntity {

    @Column(name = "name", nullable = false, updatable = false)
    private String name;

    @Email
    @Column(name = "email", nullable = false, updatable = false)
    private String email;

    @Column(name = "address", nullable = false, updatable = false)
    private String address;

    @Column(name = "price_type_id", nullable = false, updatable = false)
    private UUID priceTypeId;

    public Client(String externalId, String name, String email, String address,
                  UUID priceTypeId) {
        super(externalId);
        this.name = name;
        this.email = email;
        this.address = address;
        this.priceTypeId = priceTypeId;
    }
}
