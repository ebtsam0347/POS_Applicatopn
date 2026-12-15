package com.pos.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Every permission the code checks must exist in the Flyway seed, or nobody
 * could ever be given it. Paths are normalised so the scan works on Windows too
 * (FSHRMS lesson: a backslash filter once made this test pass while scanning nothing).
 */
class PermissionCatalogTest {

    private static final Pattern ANNOTATION = Pattern.compile("@RequirePermission\\(([^)]*)\\)");
    private static final Pattern QUOTED = Pattern.compile("\"([a-z][a-z.-]+)\"");
    private static final Pattern HAS_PERMISSION = Pattern.compile("hasPermission\\(\"([a-z][a-z.-]+)\"\\)");
    private static final Pattern SEEDED = Pattern.compile("\\('([a-z][a-z.-]+)',\\s*'[a-z]+',");

    @Test
    void everyCheckedPermissionIsSeeded() throws IOException {
        Set<String> used = new TreeSet<>();
        int files = 0;
        try (Stream<Path> paths = Files.walk(Path.of("src/main/java"))) {
            for (Path p : paths.filter(p -> p.toString().replace('\\', '/').endsWith(".java")).toList()) {
                files++;
                String src = Files.readString(p);
                Matcher a = ANNOTATION.matcher(src);
                while (a.find()) {
                    Matcher q = QUOTED.matcher(a.group(1));
                    while (q.find()) {
                        used.add(q.group(1));
                    }
                }
                Matcher h = HAS_PERMISSION.matcher(src);
                while (h.find()) {
                    used.add(h.group(1));
                }
            }
        }
        assertThat(files).as("java files scanned").isGreaterThan(20);
        assertThat(used).as("permissions found in code").isNotEmpty();

        Set<String> seeded = new TreeSet<>();
        try (Stream<Path> migrations = Files.list(Path.of("src/main/resources/db/migration"))) {
            for (Path p : migrations.filter(p -> p.toString().endsWith(".sql")).toList()) {
                Matcher m = SEEDED.matcher(Files.readString(p));
                while (m.find()) {
                    seeded.add(m.group(1));
                }
            }
        }
        assertThat(seeded).as("seeded permissions").hasSizeGreaterThan(30);
        assertThat(seeded).containsAll(used);
    }
}
