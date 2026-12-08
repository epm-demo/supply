package com.platform.supply.entities.client;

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
@Table(name = "client")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Client {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "external_id", nullable = false, updatable = false)
    private String externalId;

    @Column(name = "name", nullable = false, updatable = false)
    private String name;

    @Column(name = "email", nullable = false, updatable = false)
    private String email;

    @Column(name = "address", nullable = false, updatable = false)
    private String address;

    @Column(name = "price_type_id", nullable = false, updatable = false)
    private UUID priceTypeId;

    public Client(String externalId, String name, String email, String address,
                  UUID priceTypeId) {
        this.externalId = externalId;
        this.name = name;
        this.email = email;
        this.address = address;
        this.priceTypeId = priceTypeId;
    }
}
