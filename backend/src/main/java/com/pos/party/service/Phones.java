package com.pos.party.service;

import com.pos.common.error.ApiException;
import com.pos.common.error.Violation;
import java.util.List;
import org.springframework.http.HttpStatus;

/** Phone numbers are stored as digits only; +92 / 92 mobile numbers become 03XXXXXXXXX. */
public final class Phones {

    private Phones() {}

    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String d = raw.replaceAll("\\D", "");
        if (d.startsWith("92") && d.length() == 12) {
            d = "0" + d.substring(2);
        } else if (d.startsWith("3") && d.length() == 10) {
            d = "0" + d;
        }
        if (d.length() < 7 || d.length() > 15) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PHONE_INVALID", "This phone number doesn't look right.",
                    List.of(new Violation("phone", "invalid", "This phone number doesn't look right.")));
        }
        return d;
    }
}
