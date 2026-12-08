package com.platform.supply.api;

import com.platform.supply.api.model.PriceTypeDto;
import com.platform.supply.domain.PriceType;
import org.springframework.stereotype.Component;

@Component
class PriceTypeMapper {

    PriceTypeDto toDto(PriceType priceType) {
        return new PriceTypeDto(priceType.getId(), priceType.getExternalId(), priceType.getName(),
                priceType.isDefault());
    }
}
