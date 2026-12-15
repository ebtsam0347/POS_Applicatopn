package com.pos.common.security;

import com.pos.common.error.ApiException;
import java.util.Optional;

/** Request-scoped holder filled by {@link JwtAuthenticationFilter}. */
public final class CurrentUserHolder {

    private static final ThreadLocal<CurrentUser> HOLDER = new ThreadLocal<>();

    private CurrentUserHolder() {}

    public static void set(CurrentUser user) {
        HOLDER.set(user);
    }

    public static void clear() {
        HOLDER.remove();
    }

    public static Optional<CurrentUser> get() {
        return Optional.ofNullable(HOLDER.get());
    }

    public static CurrentUser require() {
        return get().orElseThrow(() -> ApiException.unauthorized("UNAUTHENTICATED", "Please sign in."));
    }

    /** Username for audit columns; "system" for start-up jobs and migrations. */
    public static String actor() {
        return get().map(CurrentUser::username).orElse("system");
    }
}
