package com.pos.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.pos.catalog.service.Barcodes;
import org.junit.jupiter.api.Test;

class BarcodesTest {

    @Test
    void knownEan13CheckDigit() {
        // 4006381333931 is a textbook-valid EAN-13
        assertThat(Barcodes.checkDigit("400638133393")).isEqualTo(1);
        assertThat(Barcodes.isValidEan13("4006381333931")).isTrue();
        assertThat(Barcodes.isValidEan13("4006381333932")).isFalse();
    }

    @Test
    void inStoreBarcodesAreValidAndStartWith20() {
        String code = Barcodes.inStore(42);
        assertThat(code).hasSize(13).startsWith("200000000042");
        assertThat(Barcodes.isValidEan13(code)).isTrue();
    }

    @Test
    void acceptsCode128TextButNotJunk() {
        assertThat(Barcodes.isAcceptable("UG-BJ-01-BLK-L")).isTrue();
        assertThat(Barcodes.isAcceptable("12 34")).isFalse();
        assertThat(Barcodes.isAcceptable("1234567890123")).isFalse(); // 13 digits with a wrong check digit
    }
}
