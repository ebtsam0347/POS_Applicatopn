package com.pos.catalog.service;

/** EAN-13 helpers. Our own barcodes start with 20 (the range shops use in-store). */
public final class Barcodes {

    public static final String IN_STORE_PREFIX = "20";

    private Barcodes() {}

    public static String inStore(long number) {
        if (number < 0 || number > 9_999_999_999L) {
            throw new IllegalArgumentException("Barcode number out of range: " + number);
        }
        String twelve = IN_STORE_PREFIX + String.format("%010d", number);
        return twelve + checkDigit(twelve);
    }

    /** Check digit for the first 12 digits of an EAN-13. */
    public static int checkDigit(String twelveDigits) {
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int d = twelveDigits.charAt(i) - '0';
            sum += (i % 2 == 0) ? d : d * 3;
        }
        return (10 - sum % 10) % 10;
    }

    public static boolean isValidEan13(String code) {
        return code != null && code.matches("\\d{13}")
                && checkDigit(code.substring(0, 12)) == code.charAt(12) - '0';
    }

    /** Barcodes from suppliers or Shopify: EAN-13, UPC-A, or Code 128 text (letters, digits, dash). */
    public static boolean isAcceptable(String code) {
        if (code == null || code.isBlank() || code.length() > 40) {
            return false;
        }
        if (code.matches("\\d{13}")) {
            return isValidEan13(code);
        }
        return code.matches("[A-Za-z0-9-]{4,40}");
    }
}
