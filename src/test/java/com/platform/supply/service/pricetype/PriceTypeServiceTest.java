package com.platform.supply.service.pricetype;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.supply.dto.PriceTypeCreateRequestDto;
import com.platform.supply.dto.PriceTypeDto;
import com.platform.supply.entities.pricetype.PriceType;
import com.platform.supply.repositories.PriceTypeRepository;
import com.platform.supply.service.exceptions.ResourceConflictException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
class PriceTypeServiceTest {

    private static final String EXTERNAL_ID = "PT-RETAIL";
    private static final String NAME = "Retail";

    @Mock
    private PriceTypeRepository priceTypeRepository;

    @Spy
    private PriceTypeMapper priceTypeMapper = new PriceTypeMapper();

    @InjectMocks
    private PriceTypeService priceTypeService;

    @Test
    void createPriceType_shouldThrowConflict_whenExternalIdAlreadyExists() {
        when(priceTypeRepository.existsByExternalId(EXTERNAL_ID)).thenReturn(true);

        assertThatThrownBy(() -> priceTypeService.createPriceType(request(false)))
                .isInstanceOf(ResourceConflictException.class)
                .hasMessageContaining(EXTERNAL_ID);
        verify(priceTypeRepository, never()).save(any());
    }

    @Test
    void createPriceType_shouldThrowConflict_whenDefaultRequestedAndDefaultExists() {
        when(priceTypeRepository.existsByExternalId(EXTERNAL_ID)).thenReturn(false);
        when(priceTypeRepository.existsByIsDefaultTrue()).thenReturn(true);

        assertThatThrownBy(() -> priceTypeService.createPriceType(request(true)))
                .isInstanceOf(ResourceConflictException.class);
        verify(priceTypeRepository, never()).save(any());
    }

    @Test
    void createPriceType_shouldSaveDefaultPriceType_whenNoDefaultExists() {
        when(priceTypeRepository.existsByExternalId(EXTERNAL_ID)).thenReturn(false);
        when(priceTypeRepository.existsByIsDefaultTrue()).thenReturn(false);
        stubSaveReturningArgument();

        var created = priceTypeService.createPriceType(request(true));

        assertThat(created.getExternalId()).isEqualTo(EXTERNAL_ID);
        assertThat(created.getName()).isEqualTo(NAME);
        assertThat(created.getIsDefault()).isTrue();
    }

    @Test
    void createPriceType_shouldSaveNonDefaultPriceType_whenDefaultAlreadyExists() {
        when(priceTypeRepository.existsByExternalId(EXTERNAL_ID)).thenReturn(false);
        stubSaveReturningArgument();

        var created = priceTypeService.createPriceType(request(false));

        assertThat(created.getIsDefault()).isFalse();
        verify(priceTypeRepository, never()).existsByIsDefaultTrue();
    }

    @Test
    void listPriceTypes_shouldReturnPriceTypesSortedByName_whenCalled() {
        var priceTypes = List.of(new PriceType("PT-1", "Retail", true), new PriceType("PT-2", "Wholesale", false));
        when(priceTypeRepository.findAll(Sort.by("name"))).thenReturn(priceTypes);

        var listed = priceTypeService.listPriceTypes();

        assertThat(listed)
                .extracting(PriceTypeDto::getExternalId, PriceTypeDto::getName, PriceTypeDto::getIsDefault)
                .containsExactly(tuple("PT-1", "Retail", true), tuple("PT-2", "Wholesale", false));
    }

    private static PriceTypeCreateRequestDto request(boolean isDefault) {
        return new PriceTypeCreateRequestDto(EXTERNAL_ID, NAME).isDefault(isDefault);
    }

    private void stubSaveReturningArgument() {
        when(priceTypeRepository.save(any(PriceType.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }
}
