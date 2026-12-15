package com.pos.catalog.support;

import java.util.Comparator;
import java.util.Locale;
import java.util.Map;

/**
 * Garment sizes in the order people expect (S, M, L, XL ... and 28, 30, 32 ...),
 * not alphabetical (L, M, S, XL).
 */
public final class Sizes {

    private static final Map<String, Integer> LETTER = Map.ofEntries(
            Map.entry("XXS", 1), Map.entry("XS", 2), Map.entry("S", 3), Map.entry("M", 4), Map.entry("L", 5),
            Map.entry("XL", 6), Map.entry("XXL", 7), Map.entry("2XL", 7), Map.entry("XXXL", 8), Map.entry("3XL", 8),
            Map.entry("4XL", 9), Map.entry("5XL", 10));

    /** SQL (PostgreSQL) expression list to append to ORDER BY for a size column. */
    public static String sqlOrder(String col) {
        StringBuilder sb = new StringBuilder("case upper(trim(").append(col).append("))");
        LETTER.entrySet().stream().sorted(Map.Entry.comparingByValue())
                .forEach(e -> sb.append(" when '").append(e.getKey()).append("' then ").append(e.getValue()));
        sb.append(" else 100 end, case when trim(").append(col).append(") ~ '^[0-9]{1,4}$' then cast(trim(")
                .append(col).append(") as int) end, ").append(col);
        return sb.toString();
    }

    public static final Comparator<String> ORDER = Comparator
            .comparingInt(Sizes::letterRank)
            .thenComparing(Sizes::numeric, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(s -> s == null ? "" : s, String.CASE_INSENSITIVE_ORDER);

    private static int letterRank(String s) {
        return s == null ? 100 : LETTER.getOrDefault(s.trim().toUpperCase(Locale.ROOT), 100);
    }

    private static Integer numeric(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.matches("[0-9]{1,4}") ? Integer.valueOf(t) : null;
    }

    private Sizes() {
    }
}
