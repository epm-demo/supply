package com.platform.supply.service.format;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DecimalStringsTest {

    @ParameterizedTest
    @CsvSource({
            "850, 850.00",
            "12.5, 12.50",
            "10200.00, 10200.00",
            "0, 0.00",
            "850.000000, 850.00",
            "1E+3, 1000.00"
    })
    void money_shouldFormatWithTwoDecimalPlaces_whenAmountHasAtMostTwoSignificantDecimals(String amount,
            String expected) {
        var formatted = DecimalStrings.money(new BigDecimal(amount));

        assertThat(formatted).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "1, 1",
            "1.000000, 1",
            "12.000000, 12",
            "0.500000, 0.5",
            "100, 100",
            "100.000000, 100",
            "2.125000, 2.125"
    })
    void measure_shouldDropTrailingZerosWithoutExponent_whenValueFormatted(String value, String expected) {
        var formatted = DecimalStrings.measure(new BigDecimal(value));

        assertThat(formatted).isEqualTo(expected);
    }
}
