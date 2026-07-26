package com.jeevantech.payroll.filter;

import com.jeevantech.payroll.util.LoggingUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Filter that adds correlation ID and request context to all requests.
 * This enables request tracing across logs.
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestLoggingFilter extends OncePerRequestFilter {

    private static final String CORRELATION_ID_HEADER = "X-Correlation-ID";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, 
                                    FilterChain filterChain) throws ServletException, IOException {
        
        long startTime = System.currentTimeMillis();
        
        try {
            // Get or generate correlation ID
            String correlationId = request.getHeader(CORRELATION_ID_HEADER);
            if (correlationId == null || correlationId.isEmpty()) {
                correlationId = LoggingUtils.generateCorrelationId();
            }
            
            // Set MDC context
            LoggingUtils.setCorrelationId(correlationId);
            LoggingUtils.setRequestContext(request.getRequestURI(), getClientIP(request));
            
            // Set user context if authenticated
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
                LoggingUtils.setUserContext(auth.getName());
            }
            
            // Add correlation ID to response header
            response.setHeader(CORRELATION_ID_HEADER, correlationId);
            
            // Log request
            if (log.isDebugEnabled() && !isHealthCheck(request)) {
                log.debug("Request: {} {} from {}", 
                        request.getMethod(), 
                        request.getRequestURI(),
                        getClientIP(request));
            }
            
            // Process request
            filterChain.doFilter(request, response);
            
        } finally {
            // Log response
            long duration = System.currentTimeMillis() - startTime;
            if (!isHealthCheck(request)) {
                if (response.getStatus() >= 400) {
                    log.warn("Response: {} {} - {} in {}ms", 
                            request.getMethod(),
                            request.getRequestURI(),
                            response.getStatus(),
                            duration);
                } else if (log.isDebugEnabled()) {
                    log.debug("Response: {} {} - {} in {}ms", 
                            request.getMethod(),
                            request.getRequestURI(),
                            response.getStatus(),
                            duration);
                }
            }
            
            // Clear MDC context
            LoggingUtils.clearContext();
        }
    }

    private String getClientIP(HttpServletRequest request) {
        String xfHeader = request.getHeader("X-Forwarded-For");
        if (xfHeader != null && !xfHeader.isEmpty()) {
            return xfHeader.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private boolean isHealthCheck(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.contains("/actuator") || path.contains("/health");
    }
}

