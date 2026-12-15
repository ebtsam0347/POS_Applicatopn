package com.pos.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.pos.catalog.support.Sizes;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SizesTest {

    @Test
    void lettersInWearingOrder() {
        List<String> s = new ArrayList<>(List.of("XL", "L", "XXL", "S", "M", "XS"));
        s.sort(Sizes.ORDER);
        assertThat(s).containsExactly("XS", "S", "M", "L", "XL", "XXL");
    }

    @Test
    void waistSizesNumerically() {
        List<String> s = new ArrayList<>(List.of("36", "28", "9", "30"));
        s.sort(Sizes.ORDER);
        assertThat(s).containsExactly("9", "28", "30", "36");
    }

    @Test
    void sqlOrderMentionsColumn() {
        assertThat(Sizes.sqlOrder("v.size")).contains("upper(trim(v.size))").endsWith("v.size");
    }
}
