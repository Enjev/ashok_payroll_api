package com.jeevantech.payroll.audit;

import com.jeevantech.payroll.util.ClientIp;
import com.jeevantech.payroll.security.UserPrincipal;
import com.jeevantech.payroll.util.LoggingUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Who is making the current change, and from where.
 *
 * <p>On a request thread this is read from the security context and the request. A background task
 * has neither, so {@link #wrap} carries the values of the thread that queued it. Only these values
 * travel, never the security context: background code that treats "no user" as unrestricted must
 * keep behaving that way.</p>
 *
 * @param username  login name, or empty when no user is behind the work
 */
public record ActorContext(String username, String userType, String ipAddress, String requestId,
        String requestPath) {

    public static final String SYSTEM = "SYSTEM";

    private static final ThreadLocal<ActorContext> CARRIED = new ThreadLocal<>();

    public static ActorContext current() {
        ActorContext carried = CARRIED.get();
        if (carried != null) {
            return carried;
        }

        String username = "";
        String userType = "";
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
            username = nullToEmpty(auth.getName());
            if (auth.getPrincipal() instanceof UserPrincipal principal && principal.getUserType() != null) {
                userType = principal.getUserType().name();
            }
        }

        String ip = "";
        String path = "";
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            HttpServletRequest request = attributes.getRequest();
            // Not X-Forwarded-For: a caller can put anything there. The container already resolves
            // the address behind our own proxy (server.forward-headers-strategy).
            ip = nullToEmpty(ClientIp.of(request));
            path = request.getMethod() + " " + request.getRequestURI();
        }
        return new ActorContext(username, userType, ip, nullToEmpty(MDC.get(LoggingUtils.CORRELATION_ID)), path);
    }

    /** The login name, or {@link #SYSTEM}; for created_by / updated_by columns. */
    public String usernameOrSystem() {
        return username.isEmpty() ? SYSTEM : username;
    }

    /** Captures the caller's actor now and applies it while the task runs on whatever thread. */
    public static Runnable wrap(Runnable task) {
        ActorContext captured = current();
        return () -> {
            ActorContext previous = CARRIED.get();
            CARRIED.set(captured);
            try {
                task.run();
            } finally {
                if (previous == null) {
                    CARRIED.remove();
                } else {
                    CARRIED.set(previous);
                }
            }
        };
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
