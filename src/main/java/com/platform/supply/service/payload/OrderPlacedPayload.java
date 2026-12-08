package com.platform.supply.service.payload;

import com.platform.supply.entities.Decimals;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record OrderPlacedPayload(
        @NotBlank @Size(max = 100) String sourceOrderId,
        @NotNull UUID clientId,
        @NotEmpty List<@NotNull @Valid Line> lines) {

    public record Line(
            @NotNull UUID productId,
            @NotBlank @Size(max = 255) String unitName,
            @NotNull @Positive @Digits(integer = Decimals.QUANTITY_INTEGER_DIGITS, fraction = Decimals.QUANTITY_SCALE) BigDecimal coefficient,
            @NotNull @Positive @Digits(integer = Decimals.QUANTITY_INTEGER_DIGITS, fraction = Decimals.QUANTITY_SCALE) BigDecimal quantity,
            @NotNull @PositiveOrZero @Digits(integer = Decimals.PRICE_INTEGER_DIGITS, fraction = Decimals.PRICE_SCALE) BigDecimal unitPrice) {
    }
}
