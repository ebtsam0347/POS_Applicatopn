package com.pos.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.pos.auth.config.AuthProperties;
import com.pos.auth.jwt.AuthKeys;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.DefaultResourceLoader;

class AuthKeysTest {

    private static AuthProperties props(String dir) {
        return new AuthProperties(new AuthProperties.Jwt("pos", Duration.ofMinutes(15), Duration.ofDays(7), null, null, dir),
                null, null, null, null, null);
    }

    @Test
    void keyDirIsFilledOnFirstStartAndReusedAfter(@TempDir Path dir) throws Exception {
        AuthKeys first = new AuthKeys(props(dir.toString()), new DefaultResourceLoader());
        assertThat(Files.readString(dir.resolve("jwt-private.pem"))).startsWith("-----BEGIN PRIVATE KEY-----");
        assertThat(Files.exists(dir.resolve("jwt-public.pem"))).isTrue();
        AuthKeys second = new AuthKeys(props(dir.toString()), new DefaultResourceLoader());
        assertThat(second.keyId()).isEqualTo(first.keyId());
        assertThat(second.publicKey()).isEqualTo(first.publicKey());
    }
}
