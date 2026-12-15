package com.pos.common.security;

import com.pos.common.error.ApiException;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

@Aspect
@Component
public class RequirePermissionAspect {

    @Around("@annotation(com.pos.common.security.RequirePermission) "
            + "|| @within(com.pos.common.security.RequirePermission)")
    public Object enforce(ProceedingJoinPoint pjp) throws Throwable {
        Method m = ((MethodSignature) pjp.getSignature()).getMethod();
        RequirePermission a = m.getAnnotation(RequirePermission.class);
        if (a == null) {
            a = m.getDeclaringClass().getAnnotation(RequirePermission.class);
        }
        CurrentUser user = CurrentUserHolder.require();
        boolean ok = a.matchAll()
                ? Arrays.stream(a.value()).allMatch(user::hasPermission)
                : Arrays.stream(a.value()).anyMatch(user::hasPermission);
        if (!ok) {
            throw ApiException.forbidden("PERMISSION_DENIED", "You don't have permission to do this.");
        }
        return pjp.proceed();
    }
}
