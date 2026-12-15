package com.pos;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * One PostgreSQL 17 container and one Spring context shared by every
 * integration test (needs Docker running). The admin's first-start password
 * change is done once, through the API.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTestBase {

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("postgres:17-alpine")).withDatabaseName("pos");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    protected static final String ADMIN_PASSWORD = "OwnerPass2026";
    protected static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired protected MockMvc mvc;
    @Autowired protected JdbcTemplate jdbc;

    @BeforeEach
    void ensureAdminReady() throws Exception {
        Boolean mustChange = jdbc.queryForObject(
                "select must_change_password from auth.users where username = 'admin'", Boolean.class);
        if (Boolean.TRUE.equals(mustChange)) {
            String token = token(login("admin", "FirstStart2026"));
            mvc.perform(post("/auth/me/password").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json("currentPassword", "FirstStart2026", "newPassword", ADMIN_PASSWORD)))
                    .andExpect(status().isOk());
        }
    }

    protected String adminToken() throws Exception {
        return token(login("admin", ADMIN_PASSWORD));
    }

    /** A signed-in user of the given role whose password is already changed. */
    protected String readyUser(String role) throws Exception {
        String username = newUserWithPassword(adminToken(), role);
        return token(login(username, "Temp12345"));
    }

    /** User whose temporary password Temp12345 works without the change step (test shortcut). */
    protected String newUserWithPassword(String admin, String role) throws Exception {
        String username = newUser(admin, role);
        jdbc.update("update auth.users set must_change_password = false where username = ?", username);
        return username;
    }

    protected String newUser(String admin, String role) throws Exception {
        String username = "user" + SEQ.incrementAndGet() + "x" + System.nanoTime() % 100000;
        long roleId = jdbc.queryForObject("select id from auth.roles where code = ?", Long.class, role);
        long main = jdbc.queryForObject("select id from core.branches where code = 'MAIN'", Long.class);
        mvc.perform(post("/admin/users").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"fullName\":\"Test User\","
                                + "\"temporaryPassword\":\"Temp12345\",\"roleIds\":[" + roleId + "],"
                                + "\"branchIds\":[" + main + "],\"defaultBranchId\":" + main + "}"))
                .andExpect(status().isCreated());
        return username;
    }

    protected MvcResult login(String username, String password) throws Exception {
        return mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json("username", username, "password", password)))
                .andExpect(status().isOk()).andReturn();
    }

    protected static String token(MvcResult r) throws Exception {
        return JsonPath.read(body(r), "$.accessToken");
    }

    protected static String body(MvcResult r) throws Exception {
        return r.getResponse().getContentAsString();
    }

    protected static String json(String... kv) {
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < kv.length; i += 2) {
            if (i > 0) sb.append(',');
            sb.append('"').append(kv[i]).append("\":\"").append(kv[i + 1]).append('"');
        }
        return sb.append('}').toString();
    }
}
