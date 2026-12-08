package com.platform.supply.service.pricetype;

import com.platform.supply.dto.PriceTypeDto;
import com.platform.supply.entities.pricetype.PriceType;
import org.springframework.stereotype.Component;

@Component
public class PriceTypeMapper {

    public PriceTypeDto toDto(PriceType priceType) {
        return new PriceTypeDto(priceType.getId(), priceType.getExternalId(), priceType.getName(),
                priceType.isDefault());
    }
}
