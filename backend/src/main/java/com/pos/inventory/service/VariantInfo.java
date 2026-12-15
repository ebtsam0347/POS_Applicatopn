package com.pos.inventory.service;

import com.pos.common.error.ApiException;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** SKU and a readable name ("Bomber Jacket — Black / L") for item lines. */
@Component
@RequiredArgsConstructor
public class VariantInfo {

    private final NamedParameterJdbcTemplate jdbc;

    public record Info(long variantId, String sku, String barcode, String label, BigDecimal price, boolean active) {}

    public Map<Long, Info> of(Collection<Long> ids) {
        Map<Long, Info> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        jdbc.query("""
                select v.id, v.sku, v.barcode, p.name, v.colour, v.size, v.price, (v.active and p.active) as active
                from catalog.variants v join catalog.products p on p.id = v.product_id
                where v.id in (:ids)""", new MapSqlParameterSource("ids", ids), rs -> {
            String options = String.join(" / ", java.util.stream.Stream.of(rs.getString("colour"), rs.getString("size"))
                    .filter(s -> s != null && !s.isBlank()).toList());
            String name = rs.getString("name");
            out.put(rs.getLong("id"), new Info(rs.getLong("id"), rs.getString("sku"), rs.getString("barcode"),
                    options.isEmpty() ? name : name + " — " + options, rs.getBigDecimal("price"), rs.getBoolean("active")));
        });
        return out;
    }

    public Map<Long, Info> require(Collection<Long> ids) {
        Map<Long, Info> m = of(ids);
        if (m.size() != ids.stream().distinct().count()) {
            throw ApiException.badRequest("ITEM_NOT_FOUND", "One of the items doesn't exist.");
        }
        return m;
    }
}
