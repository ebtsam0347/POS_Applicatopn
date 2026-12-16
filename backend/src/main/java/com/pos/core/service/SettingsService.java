package com.pos.core.service;

import com.pos.common.error.ApiException;
import com.pos.common.error.Violation;
import com.pos.core.entity.Setting;
import com.pos.core.repository.SettingRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Shop-wide settings. Only the keys listed here exist; each has a value rule. */
@Service
@RequiredArgsConstructor
public class SettingsService {

    private static final Predicate<String> ANY_TEXT = v -> v.length() <= 500;
    /** A logo is kept as a small image data URL (the settings page shrinks it before sending): ~300 KB at most. */
    static final int LOGO_MAX = 400_000;

    private static final Predicate<String> BOOL = v -> v.equals("true") || v.equals("false");

    private static final Map<String, Predicate<String>> RULES = new LinkedHashMap<>();

    static {
        RULES.put("shop.name", v -> !v.isBlank() && v.length() <= 100);
        RULES.put("shop.phone", v -> v.length() <= 30);
        RULES.put("shop.address", ANY_TEXT);
        RULES.put("receipt.footer", ANY_TEXT);
        RULES.put("shop.logo", v -> v.isEmpty() || (v.length() <= LOGO_MAX
                && v.matches("data:image/(png|jpeg|webp);base64,[A-Za-z0-9+/]+={0,2}")));
        RULES.put("shop.tagline", v -> v.length() <= 80);
        RULES.put("shop.tax-no", v -> v.length() <= 40);
        RULES.put("shop.website", v -> v.length() <= 100);
        RULES.put("shop.social", v -> v.length() <= 100);
        RULES.put("receipt.policy", ANY_TEXT);
        RULES.put("sales.cashier-max-discount-percent", v -> intBetween(v, 0, 100));
        RULES.put("inventory.allow-negative-stock", BOOL);
        RULES.put("sales.round-to", v -> v.equals("1") || v.equals("5") || v.equals("10"));
        RULES.put("sales.return-days", v -> intBetween(v, 0, 365));
        RULES.put("security.auto-lock-minutes", v -> intBetween(v, 1, 120));
        RULES.put("accounting.year-start-month", v -> intBetween(v, 1, 12));
        RULES.put("loyalty.enabled", BOOL);
        RULES.put("loyalty.points-per-100", v -> intBetween(v, 1, 100));
        RULES.put("loyalty.point-value", v -> intBetween(v, 1, 100));
        RULES.put("loyalty.min-redeem", v -> intBetween(v, 1, 100000));
        RULES.put("online.sync-enabled", BOOL);
        RULES.put("online.location-id", v -> v.isEmpty() || v.matches("gid://shopify/Location/\\d+"));
        RULES.put("online.branch-id", v -> intBetween(v, 1, Integer.MAX_VALUE));
    }

    private final SettingRepository repo;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public Map<String, String> all() {
        Map<String, String> out = new TreeMap<>();
        repo.findAll().forEach(s -> out.put(s.getKey(), s.getValue()));
        return out;
    }

    @Transactional(readOnly = true)
    public int getInt(String key, int fallback) {
        return repo.findById(key).map(s -> Integer.parseInt(s.getValue())).orElse(fallback);
    }

    @Transactional(readOnly = true)
    public boolean getBoolean(String key, boolean fallback) {
        return repo.findById(key).map(s -> Boolean.parseBoolean(s.getValue())).orElse(fallback);
    }

    @Transactional
    public Map<String, String> update(Map<String, String> changes) {
        List<Violation> bad = new ArrayList<>();
        changes.forEach((k, v) -> {
            Predicate<String> rule = RULES.get(k);
            if (rule == null) {
                bad.add(new Violation(k, "unknown", "Unknown setting."));
            } else if (v == null || !rule.test(v.trim())) {
                bad.add(new Violation(k, "invalid", "This value is not allowed."));
            }
        });
        if (!bad.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Some settings are invalid.", bad);
        }
        Map<String, Object> changed = new LinkedHashMap<>();
        changes.forEach((k, v) -> {
            String value = v.trim();
            Setting s = repo.findById(k).orElseGet(() -> new Setting(k, value));
            if (!value.equals(s.getValue()) || s.getCreatedAt() == null) {
                // The audit log notes a new logo without copying the picture into it.
                changed.put(k, k.equals("shop.logo") ? (value.isEmpty() ? "(removed)" : "(new logo)") : value);
            }
            s.setValue(value);
            repo.save(s);
        });
        if (!changed.isEmpty()) {
            audit.record("settings.updated", "settings", null, null, changed);
        }
        return all();
    }

    private static boolean intBetween(String v, int min, int max) {
        try {
            int n = Integer.parseInt(v);
            return n >= min && n <= max;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
