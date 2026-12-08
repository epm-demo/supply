package com.platform.supply.entities;

public final class Decimals {

    public static final int QUANTITY_PRECISION = 12;
    public static final int QUANTITY_SCALE = 3;
    public static final int QUANTITY_INTEGER_DIGITS = QUANTITY_PRECISION - QUANTITY_SCALE;

    public static final int PRICE_PRECISION = 12;
    public static final int PRICE_SCALE = 2;
    public static final int PRICE_INTEGER_DIGITS = PRICE_PRECISION - PRICE_SCALE;

    private Decimals() {
    }
}
