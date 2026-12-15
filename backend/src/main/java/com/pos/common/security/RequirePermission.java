package com.pos.common.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Put on every controller method (or class). The caller needs ANY of the listed
 * permissions, or ALL of them with {@code matchAll = true}. Codes must exist in
 * the Flyway permission seed; PermissionCatalogTest checks that.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePermission {

    String[] value();

    boolean matchAll() default false;
}
