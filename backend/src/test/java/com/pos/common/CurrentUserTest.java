package com.pos.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.pos.common.security.CurrentUser;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CurrentUserTest {

    private static CurrentUser user(Set<String> roles, Set<String> perms) {
        return new CurrentUser(1, "u", "U", 1, 1, roles, perms, false);
    }

    @Test
    void adminHasEverything() {
        assertThat(user(Set.of("ADMIN"), Set.of()).hasPermission("accounting.periods.close")).isTrue();
    }

    @Test
    void writeImpliesRead() {
        CurrentUser u = user(Set.of("CASHIER"), Set.of("sales.invoices.write"));
        assertThat(u.hasPermission("sales.invoices.read")).isTrue();
        assertThat(u.hasPermission("sales.invoices.void")).isFalse();
    }

    @Test
    void moduleAdminImpliesModule() {
        CurrentUser u = user(Set.of("X"), Set.of("inventory.admin"));
        assertThat(u.hasPermission("inventory.counts.approve")).isTrue();
        assertThat(u.hasPermission("sales.invoices.read")).isFalse();
    }

    @Test
    void exactOnlyOtherwise() {
        CurrentUser u = user(Set.of("X"), Set.of("catalog.products.read"));
        assertThat(u.hasPermission("catalog.products.write")).isFalse();
    }
}
