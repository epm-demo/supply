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
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PriceTypeService {

    private final PriceTypeRepository priceTypeRepository;
    private final PriceTypeMapper priceTypeMapper;

    @Transactional
    public PriceTypeDto createPriceType(PriceTypeCreateRequestDto request) {
        var externalId = request.getExternalId();
        var isDefault = Boolean.TRUE.equals(request.getIsDefault());
        if (priceTypeRepository.existsByExternalId(externalId)) {
            throw new ResourceConflictException("Price type with external id %s already exists".formatted(externalId));
        }
        if (isDefault && priceTypeRepository.existsByIsDefaultTrue()) {
            throw new ResourceConflictException("A default price type already exists");
        }
        var priceType = priceTypeRepository.save(new PriceType(externalId, request.getName(), isDefault));
        return priceTypeMapper.toDto(priceType);
    }

    @Transactional(readOnly = true)
    public List<PriceTypeDto> listPriceTypes() {
        return priceTypeRepository.findAll(Sort.by("name"))
                .stream()
                .map(priceTypeMapper::toDto)
                .toList();
    }
}
