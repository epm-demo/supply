package com.platform.supply.service;

import java.util.UUID;

public record NewClient(String externalId, String name, String address, UUID priceTypeId) {
}
