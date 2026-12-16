package com.pos.online.service;

import com.pos.core.service.SettingsService;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/** Pieces held for online orders not yet packed, at the branch that packs them. */
@Service
@RequiredArgsConstructor
public class OnlineReservations {

    private final NamedParameterJdbcTemplate jdbc;
    private final SettingsService settings;

    public Map<Long, Integer> reserved(long branchId, Collection<Long> variantIds) {
        Map<Long, Integer> out = new HashMap<>();
        if (variantIds.isEmpty() || branchId != settings.getInt("online.branch-id", 1)) return out;
        jdbc.query("""
                select l.variant_id, sum(l.qty) from online.order_lines l join online.orders o on o.id = l.order_id
                where o.status = 'OPEN' and o.branch_id = :b and l.variant_id in (:v) group by l.variant_id""",
                new MapSqlParameterSource("b", branchId).addValue("v", variantIds), rs -> {
                    out.put(rs.getLong(1), rs.getInt(2));
                });
        return out;
    }
}
