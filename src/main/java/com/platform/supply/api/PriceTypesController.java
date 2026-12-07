package com.platform.supply.api;

import com.platform.supply.api.model.PriceTypeCreateRequestDto;
import com.platform.supply.api.model.PriceTypeDto;
import com.platform.supply.service.PriceTypeService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class PriceTypesController implements PriceTypesApi {

    private final PriceTypeService priceTypeService;
    private final PriceTypeMapper priceTypeMapper;

    @Override
    public ResponseEntity<PriceTypeDto> createPriceType(PriceTypeCreateRequestDto request) {
        var priceType = priceTypeService.createPriceType(request.getExternalId(), request.getName(),
                Boolean.TRUE.equals(request.getIsDefault()));
        return ResponseEntity.status(HttpStatus.CREATED).body(priceTypeMapper.toDto(priceType));
    }

    @Override
    public ResponseEntity<List<PriceTypeDto>> listPriceTypes() {
        var priceTypes = priceTypeService.listPriceTypes().stream().map(priceTypeMapper::toDto).toList();
        return ResponseEntity.ok(priceTypes);
    }
}
