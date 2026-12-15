package com.pos.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pos.auth.service.OverrideService;
import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUser;
import com.pos.common.security.CurrentUserHolder;
import com.pos.IntegrationTestBase;
import jakarta.servlet.http.Cookie;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/** End-to-end auth rules against a real PostgreSQL 17 (needs Docker running). */
class AuthFlowIntegrationTest extends IntegrationTestBase {

    @Autowired OverrideService overrides;

    @Test
    void firstSignInMustChangePasswordBeforeAnythingElse() throws Exception {
        String admin = adminToken();
        String username = newUser(admin, "CASHIER");
        MvcResult first = login(username, "Temp12345");
        assertThat((Boolean) JsonPath.read(body(first), "$.user.mustChangePassword")).isTrue();
        String token = token(first);

        mvc.perform(get("/settings").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));

        MvcResult changed = mvc.perform(post("/auth/me/password").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("currentPassword", "Temp12345", "newPassword", "Better2026x")))
                .andExpect(status().isOk()).andReturn();
        mvc.perform(get("/settings").header("Authorization", "Bearer " + token(changed)))
                .andExpect(status().isOk());
    }

    @Test
    void fiveWrongPasswordsLockTheAccount() throws Exception {
        String username = newUser(adminToken(), "CASHIER");
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(json("username", username, "password", "wrong-" + i)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        }
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json("username", username, "password", "Temp12345")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
    }

    @Test
    void reusedRefreshTokenEndsEverySession() throws Exception {
        MvcResult first = login("admin", ADMIN_PASSWORD);
        Cookie original = first.getResponse().getCookie("pos_refresh");
        assertThat(original).isNotNull();
        assertThat(original.isHttpOnly()).isTrue();

        MvcResult refreshed = mvc.perform(post("/auth/refresh").cookie(original))
                .andExpect(status().isOk()).andReturn();
        Cookie rotated = refreshed.getResponse().getCookie("pos_refresh");
        assertThat(rotated.getValue()).isNotEqualTo(original.getValue());

        mvc.perform(post("/auth/refresh").cookie(original))
                .andExpect(status().isUnauthorized());
        // the theft check also ended the newer session
        mvc.perform(post("/auth/refresh").cookie(rotated))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void cashierCannotManageUsersButSeesOwnAccount() throws Exception {
        String cashier = readyUser("CASHIER");
        mvc.perform(get("/admin/users").header("Authorization", "Bearer " + cashier))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PERMISSION_DENIED"));
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + cashier))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branch.code").value("MAIN"));
    }

    @Test
    void noTokenMeansUnauthenticated() throws Exception {
        mvc.perform(get("/admin/users")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminCannotChangeOwnRolesAndLastAdminStays() throws Exception {
        String admin = adminToken();
        long adminId = jdbc.queryForObject("select id from auth.users where username = 'admin'", Long.class);
        long cashierRole = jdbc.queryForObject("select id from auth.roles where code = 'CASHIER'", Long.class);
        mvc.perform(put("/admin/users/" + adminId + "/roles").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleIds\":[" + cashierRole + "]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CANNOT_CHANGE_OWN_ROLES"));
    }

    @Test
    void managerOverrideWorksOnceOnly() throws Exception {
        String manager = newUserWithPassword(adminToken(), "MANAGER");
        String cashier = readyUser("CASHIER");
        MvcResult r = mvc.perform(post("/auth/override").header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("username", manager, "password", "Temp12345",
                                "permission", "sales.invoices.void", "action", "VOID_INVOICE",
                                "reference", "MAIN-1")))
                .andExpect(status().isOk()).andReturn();
        String overrideToken = JsonPath.read(body(r), "$.overrideToken");

        CurrentUserHolder.set(new CurrentUser(1, "cashier", "C", 1, 1, Set.of("CASHIER"), Set.of(), false));
        try {
            assertThat(overrides.consume(overrideToken, "sales.invoices.void", "VOID_INVOICE")).isEqualTo(manager);
            assertThatThrownBy(() -> overrides.consume(overrideToken, "sales.invoices.void", "VOID_INVOICE"))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("already used");
        } finally {
            CurrentUserHolder.clear();
        }
    }

    @Test
    void cashierCannotApproveTheirOwnVoid() throws Exception {
        String cashierName = newUserWithPassword(adminToken(), "CASHIER");
        String cashier = token(login(cashierName, "Temp12345"));
        mvc.perform(post("/auth/override").header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("username", cashierName, "password", "Temp12345",
                                "permission", "sales.invoices.void", "action", "VOID_INVOICE")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("APPROVER_NOT_ALLOWED"));
    }
}
