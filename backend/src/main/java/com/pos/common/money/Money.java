package com.pos.common.money;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * All money is BigDecimal, numeric(15,2) in the database, rupees, no unit suffix.
 * Bills are paid in whole rupees: the total is rounded once with {@link #whole}
 * and the difference goes to the Round-off account (phase 3).
 */
public final class Money {

    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);

    private Money() {}

    /** Scale-2 value, HALF_UP. */
    public static BigDecimal of(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    /** Whole rupees, HALF_UP, kept at scale 2 so it fits numeric(15,2). */
    public static BigDecimal whole(BigDecimal v) {
        return v.setScale(0, RoundingMode.HALF_UP).setScale(2, RoundingMode.UNNECESSARY);
    }

    public static boolean isZero(BigDecimal v) {
        return v.signum() == 0;
    }
}
