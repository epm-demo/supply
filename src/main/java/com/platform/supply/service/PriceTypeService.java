package com.platform.supply.service;

import com.platform.supply.domain.PriceType;
import com.platform.supply.domain.PriceTypeRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PriceTypeService {

    private final PriceTypeRepository priceTypeRepository;

    @Transactional
    public PriceType createPriceType(String externalId, String name, boolean isDefault) {
        if (priceTypeRepository.existsByExternalId(externalId)) {
            throw new ResourceConflictException("Price type with external id %s already exists".formatted(externalId));
        }
        if (isDefault && priceTypeRepository.existsByIsDefaultTrue()) {
            throw new ResourceConflictException("A default price type already exists");
        }
        return priceTypeRepository.save(new PriceType(externalId, name, isDefault));
    }

    @Transactional(readOnly = true)
    public List<PriceType> listPriceTypes() {
        return priceTypeRepository.findAll(Sort.by("name"));
    }
}
