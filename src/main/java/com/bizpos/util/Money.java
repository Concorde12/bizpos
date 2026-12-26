package com.bizpos.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Money and number helpers. All money values are BigDecimal with 2 decimals. */
public final class Money {

    private Money() {
    }

    public static BigDecimal round2(BigDecimal value) {
        if (value == null) return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
    }

    /** Convert any numeric or text value to BigDecimal (0 on failure). */
    public static BigDecimal toBig(Object value) {
        if (value == null) return BigDecimal.ZERO;
        if (value instanceof BigDecimal bd) return bd;
        if (value instanceof Number n) return BigDecimal.valueOf(n.doubleValue());
        try {
            return new BigDecimal(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }

    public static double dbl(Object value) {
        return toBig(value).doubleValue();
    }

    public static double dbl(BigDecimal value) {
        return value == null ? 0d : value.doubleValue();
    }

    /** Percent = part / whole * 100, rounded to 2 decimals; 0 when whole is 0 or negative. */
    public static BigDecimal percent(BigDecimal part, BigDecimal whole) {
        if (whole == null || whole.signum() <= 0) return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        return part.multiply(BigDecimal.valueOf(100)).divide(whole, 2, RoundingMode.HALF_UP);
    }
}
