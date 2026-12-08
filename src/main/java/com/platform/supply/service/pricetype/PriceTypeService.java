package com.platform.supply.service.pricetype;

import com.platform.supply.dto.PriceTypeCreateRequestDto;
import com.platform.supply.dto.PriceTypeDto;
import com.platform.supply.entities.pricetype.PriceType;
import com.platform.supply.repositories.PriceTypeRepository;
import com.platform.supply.service.exceptions.ResourceConflictException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PriceTypeService {

    private final PriceTypeRepository priceTypeRepository;
    private final PriceTypeMapper priceTypeMapper;

    public PriceTypeDto createPriceType(PriceTypeCreateRequestDto request) {
        var isDefault = Boolean.TRUE.equals(request.getIsDefault());
        validate(request.getExternalId(), isDefault);
        var priceType = priceTypeRepository.save(new PriceType(request.getExternalId(), request.getName(), isDefault));
        return priceTypeMapper.toDto(priceType);
    }

    public List<PriceTypeDto> listPriceTypes() {
        return priceTypeRepository.findAll(Sort.by("name"))
                .stream()
                .map(priceTypeMapper::toDto)
                .toList();
    }

    private void validate(String externalId, boolean isDefault) {
        if (priceTypeRepository.existsByExternalId(externalId)) {
            throw new ResourceConflictException("Price type with external id %s already exists".formatted(externalId));
        }
        if (isDefault && priceTypeRepository.existsByIsDefaultTrue()) {
            throw new ResourceConflictException("A default price type already exists");
        }
    }
}
