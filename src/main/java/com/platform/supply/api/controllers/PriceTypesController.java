package com.platform.supply.api.controllers;

import com.platform.supply.api.PriceTypesApi;
import com.platform.supply.dto.PriceTypeCreateRequestDto;
import com.platform.supply.dto.PriceTypeDto;
import com.platform.supply.service.pricetype.PriceTypeService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class PriceTypesController implements PriceTypesApi {

    private final PriceTypeService priceTypeService;

    @Override
    public ResponseEntity<PriceTypeDto> createPriceType(PriceTypeCreateRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(priceTypeService.createPriceType(request));
    }

    @Override
    public ResponseEntity<List<PriceTypeDto>> listPriceTypes() {
        return ResponseEntity.ok(priceTypeService.listPriceTypes());
    }
}
