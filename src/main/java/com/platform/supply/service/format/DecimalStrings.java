package com.platform.supply.service.format;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class DecimalStrings {

    private static final int MONEY_SCALE = 2;

    private DecimalStrings() {
    }

    public static String money(BigDecimal amount) {
        return amount.setScale(MONEY_SCALE, RoundingMode.UNNECESSARY).toPlainString();
    }

    public static String measure(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
