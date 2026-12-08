package com.platform.supply.service.payload;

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
        @NotNull @Size(min = 3, max = 3) String currency,
        @NotEmpty List<@NotNull @Valid Line> lines) {

    public record Line(
            @NotNull UUID productId,
            @NotBlank @Size(max = 255) String unitName,
            @NotNull @Positive @Digits(integer = 13, fraction = 6) BigDecimal coefficient,
            @NotNull @Positive @Digits(integer = 13, fraction = 6) BigDecimal quantity,
            @NotNull @PositiveOrZero @Digits(integer = 17, fraction = 2) BigDecimal unitPrice) {
    }
}
