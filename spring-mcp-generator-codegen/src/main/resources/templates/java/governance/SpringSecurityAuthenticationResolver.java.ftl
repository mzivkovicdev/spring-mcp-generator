package ${basePackage}.governance;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class SpringSecurityAuthenticationResolver {

    private SpringSecurityAuthenticationResolver() {
    }

    static Optional<ResolvedAuthentication> resolve() {
        try {
            Class<?> securityContextHolderClass =
                    Class.forName("org.springframework.security.core.context.SecurityContextHolder");
            Method getContextMethod = securityContextHolderClass.getMethod("getContext");
            Object securityContext = getContextMethod.invoke(null);
            if (securityContext == null) {
                return Optional.empty();
            }

            Method getAuthenticationMethod = securityContext.getClass().getMethod("getAuthentication");
            Object authentication = getAuthenticationMethod.invoke(securityContext);
            if (authentication == null) {
                return Optional.empty();
            }

            Boolean authenticated = invokeBoolean(authentication, "isAuthenticated");
            if (!Boolean.TRUE.equals(authenticated)) {
                return Optional.empty();
            }

            String subject = normalizeSubject(invokeObject(authentication, "getName"));
            if (subject == null) {
                subject = normalizeSubject(invokeObject(authentication, "getPrincipal"));
            }
            if (subject == null) {
                return Optional.empty();
            }

            return Optional.of(new ResolvedAuthentication(subject, true, resolveAuthorities(authentication)));
        } catch (ClassNotFoundException ex) {
            return Optional.empty();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return Optional.empty();
        }
    }

    private static List<String> resolveAuthorities(Object authentication) {
        Object authorities = invokeObject(authentication, "getAuthorities");
        if (!(authorities instanceof Iterable<?> iterable)) {
            return List.of();
        }

        List<String> values = new ArrayList<>();
        for (Object authority : iterable) {
            if (authority == null) {
                continue;
            }
            String value = normalizeSubject(resolveAuthorityValue(authority));
            if (value != null) {
                values.add(value);
            }
        }
        return List.copyOf(values);
    }

    private static Object resolveAuthorityValue(Object authority) {
        try {
            Method getAuthorityMethod = authority.getClass().getMethod("getAuthority");
            return getAuthorityMethod.invoke(authority);
        } catch (ReflectiveOperationException ex) {
            return authority;
        }
    }

    private static Boolean invokeBoolean(Object target, String methodName) {
        Object value = invokeObject(target, methodName);
        return value instanceof Boolean bool ? bool : null;
    }

    private static Object invokeObject(Object target, String methodName) {
        try {
            Method method = target.getClass().getMethod(methodName);
            return method.invoke(target);
        } catch (ReflectiveOperationException ex) {
            return null;
        }
    }

    private static String normalizeSubject(Object value) {
        if (value == null) {
            return null;
        }
        String normalized = String.valueOf(value).trim();
        return normalized.isEmpty() ? null : normalized;
    }

    record ResolvedAuthentication(
            String subject,
            boolean authenticated,
            List<String> authorities
    ) {
        ResolvedAuthentication {
            authorities = authorities == null ? List.of() : List.copyOf(authorities);
        }
    }
}
