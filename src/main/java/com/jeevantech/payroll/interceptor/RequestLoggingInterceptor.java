package com.jeevantech.payroll.interceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

import java.time.Duration;
import java.time.Instant;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
public class RequestLoggingInterceptor implements HandlerInterceptor {

    private static final String REQUEST_START_TIME = "requestStartTime";
    private static final String REQUEST_ID = "requestId";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // Generate unique request ID
        String requestId = UUID.randomUUID().toString();
        request.setAttribute(REQUEST_ID, requestId);
        request.setAttribute(REQUEST_START_TIME, Instant.now());

        // Log request details
        logRequest(request, requestId);

        return true;
    }

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler, 
                          ModelAndView modelAndView) {
        // This method is called after the controller method is executed
        // but before the view is rendered
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, 
                               Object handler, Exception ex) {
        // Log response details
        logResponse(request, response, ex);
    }

    private void logRequest(HttpServletRequest request, String requestId) {
        StringBuilder logMessage = new StringBuilder();
        
        logMessage.append("\n╔════════════════════════════════════════════════════════════════════════════════╗\n");
        logMessage.append("║                          INCOMING API REQUEST                                  ║\n");
        logMessage.append("╚════════════════════════════════════════════════════════════════════════════════╝\n");
        
        // Request ID
        logMessage.append(String.format("Request ID      : %s\n", requestId));
        
        // HTTP Method and URI
        logMessage.append(String.format("Method          : %s\n", request.getMethod()));
        logMessage.append(String.format("URI             : %s\n", request.getRequestURI()));
        
        // Query String
        if (request.getQueryString() != null) {
            logMessage.append(String.format("Query String    : %s\n", request.getQueryString()));
        }
        
        // Client Information
        logMessage.append(String.format("Remote Address  : %s\n", getClientIpAddress(request)));
        logMessage.append(String.format("Remote Host     : %s\n", request.getRemoteHost()));
        
        // Headers
        logMessage.append("Headers         :\n");
        Map<String, String> headers = getRequestHeaders(request);
        headers.forEach((key, value) -> {
            // Mask sensitive headers
            if (key.equalsIgnoreCase("Authorization")) {
                logMessage.append(String.format("  %s: %s\n", key, maskToken(value)));
            } else if (key.equalsIgnoreCase("Cookie")) {
                logMessage.append(String.format("  %s: [MASKED]\n", key));
            } else {
                logMessage.append(String.format("  %s: %s\n", key, value));
            }
        });
        
        // Content Type
        if (request.getContentType() != null) {
            logMessage.append(String.format("Content-Type    : %s\n", request.getContentType()));
        }
        
        // Content Length
        if (request.getContentLength() > 0) {
            logMessage.append(String.format("Content-Length  : %d bytes\n", request.getContentLength()));
        }
        
        // User Information (if authenticated)
        if (request.getUserPrincipal() != null) {
            logMessage.append(String.format("User            : %s\n", request.getUserPrincipal().getName()));
        }
        
        // Session ID
        if (request.getSession(false) != null) {
            logMessage.append(String.format("Session ID      : %s\n", request.getSession().getId()));
        }
        
        logMessage.append("────────────────────────────────────────────────────────────────────────────────\n");
        
        log.info(logMessage.toString());
    }

    private void logResponse(HttpServletRequest request, HttpServletResponse response, Exception ex) {
        Instant startTime = (Instant) request.getAttribute(REQUEST_START_TIME);
        String requestId = (String) request.getAttribute(REQUEST_ID);
        
        if (startTime == null) {
            return;
        }
        
        Duration duration = Duration.between(startTime, Instant.now());
        
        StringBuilder logMessage = new StringBuilder();
        
        logMessage.append("\n╔════════════════════════════════════════════════════════════════════════════════╗\n");
        logMessage.append("║                          API RESPONSE                                          ║\n");
        logMessage.append("╚════════════════════════════════════════════════════════════════════════════════╝\n");
        
        // Request ID
        logMessage.append(String.format("Request ID      : %s\n", requestId));
        
        // Status Code
        logMessage.append(String.format("Status Code     : %d %s\n", 
            response.getStatus(), getStatusText(response.getStatus())));
        
        // Processing Time
        logMessage.append(String.format("Processing Time : %d ms\n", duration.toMillis()));
        
        // Response Headers
        logMessage.append("Response Headers:\n");
        response.getHeaderNames().forEach(headerName -> {
            logMessage.append(String.format("  %s: %s\n", headerName, response.getHeader(headerName)));
        });
        
        // Exception (if any)
        if (ex != null) {
            logMessage.append(String.format("Exception       : %s\n", ex.getClass().getSimpleName()));
            logMessage.append(String.format("Error Message   : %s\n", ex.getMessage()));
        }
        
        logMessage.append("────────────────────────────────────────────────────────────────────────────────\n");
        
        // Log at appropriate level based on status code
        if (response.getStatus() >= 500) {
            log.error(logMessage.toString());
        } else if (response.getStatus() >= 400) {
            log.warn(logMessage.toString());
        } else {
            log.info(logMessage.toString());
        }
    }

    private Map<String, String> getRequestHeaders(HttpServletRequest request) {
        Map<String, String> headers = new HashMap<>();
        Enumeration<String> headerNames = request.getHeaderNames();
        
        while (headerNames.hasMoreElements()) {
            String headerName = headerNames.nextElement();
            headers.put(headerName, request.getHeader(headerName));
        }
        
        return headers;
    }

    private String getClientIpAddress(HttpServletRequest request) {
        String[] headerNames = {
            "X-Forwarded-For",
            "Proxy-Client-IP",
            "WL-Proxy-Client-IP",
            "HTTP_X_FORWARDED_FOR",
            "HTTP_X_FORWARDED",
            "HTTP_X_CLUSTER_CLIENT_IP",
            "HTTP_CLIENT_IP",
            "HTTP_FORWARDED_FOR",
            "HTTP_FORWARDED",
            "HTTP_VIA",
            "REMOTE_ADDR"
        };

        for (String header : headerNames) {
            String ip = request.getHeader(header);
            if (ip != null && !ip.isEmpty() && !"unknown".equalsIgnoreCase(ip)) {
                // Handle multiple IPs in X-Forwarded-For
                if (ip.contains(",")) {
                    ip = ip.split(",")[0].trim();
                }
                return ip;
            }
        }

        return request.getRemoteAddr();
    }

    private String maskToken(String token) {
        if (token == null || token.length() < 20) {
            return "[MASKED]";
        }
        
        // Show Bearer prefix and first/last few characters
        if (token.startsWith("Bearer ")) {
            String actualToken = token.substring(7);
            if (actualToken.length() > 20) {
                return "Bearer " + actualToken.substring(0, 10) + "..." + 
                       actualToken.substring(actualToken.length() - 10);
            }
        }
        
        return "[MASKED]";
    }

    private String getStatusText(int statusCode) {
        return switch (statusCode) {
            case 200 -> "OK";
            case 201 -> "Created";
            case 204 -> "No Content";
            case 400 -> "Bad Request";
            case 401 -> "Unauthorized";
            case 403 -> "Forbidden";
            case 404 -> "Not Found";
            case 500 -> "Internal Server Error";
            case 502 -> "Bad Gateway";
            case 503 -> "Service Unavailable";
            default -> "";
        };
    }
}
