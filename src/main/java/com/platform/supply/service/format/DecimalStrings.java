package com.platform.supply.service.format;

import com.platform.supply.entities.Decimals;
import java.math.BigDecimal;
import java.math.RoundingMode;

public final class DecimalStrings {

    private DecimalStrings() {
    }

    public static String money(BigDecimal amount) {
        return amount.setScale(Decimals.PRICE_SCALE, RoundingMode.UNNECESSARY).toPlainString();
    }

    public static String measure(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
