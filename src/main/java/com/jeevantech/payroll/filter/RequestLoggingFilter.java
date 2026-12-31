package com.jeevantech.payroll.filter;

import com.jeevantech.payroll.util.ClientIp;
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
            if (!isHealthCheck(request) && !isRoutine(request, response)) {
                String line = "Response: {} {} - {} in {}ms";
                Object[] values = {request.getMethod(), request.getRequestURI(), response.getStatus(), duration};
                if (response.getStatus() >= 500) {
                    log.error(line, values);
                } else if (response.getStatus() >= 400) {
                    log.warn(line, values);
                } else {
                    log.info(line, values);
                }
            }
            
            // Clear MDC context
            LoggingUtils.clearContext();
        }
    }

    private String getClientIP(HttpServletRequest request) {
        return ClientIp.of(request);
    }

    /** Browser pre-flights and the machines' constant polling: worth a line only when they fail. */
    private boolean isRoutine(HttpServletRequest request, HttpServletResponse response) {
        return response.getStatus() < 400
                && ("OPTIONS".equals(request.getMethod()) || request.getRequestURI().contains("/getrequest"));
    }

    private boolean isHealthCheck(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.contains("/actuator") || path.contains("/health");
    }
}

