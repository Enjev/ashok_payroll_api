package com.jeevantech.payroll.filter;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.util.ContentCachingRequestWrapper;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.util.Arrays;
import java.util.List;

/**
 * Filter to log request and response bodies
 * This is optional and can be disabled in production for performance
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class RequestResponseLoggingFilter implements Filter {

    private static final int MAX_PAYLOAD_LENGTH = 10000; // 10KB max
    
    // Paths to exclude from body logging (use exact prefixes to avoid false matches)
    private static final List<String> EXCLUDED_PATH_PREFIXES = Arrays.asList(
            "/actuator/",
            "/swagger-ui/",
            "/v3/api-docs"
    );

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        // Skip if path is excluded
        if (isExcluded(httpRequest.getRequestURI())) {
            chain.doFilter(request, response);
            return;
        }

        // Wrap request and response to cache content
        ContentCachingRequestWrapper requestWrapper = new ContentCachingRequestWrapper(httpRequest, MAX_PAYLOAD_LENGTH);
        ContentCachingResponseWrapper responseWrapper = new ContentCachingResponseWrapper(httpResponse);

        try {
            // Process the request
            chain.doFilter(requestWrapper, responseWrapper);
        } finally {
            // Log request body
            logRequestBody(requestWrapper);
            
            // Log response body
            logResponseBody(responseWrapper);
            
            // Copy response body to actual response
            responseWrapper.copyBodyToResponse();
        }
    }

    private void logRequestBody(ContentCachingRequestWrapper request) {
        byte[] content = request.getContentAsByteArray();
        
        if (content.length > 0) {
            String contentType = request.getContentType();
            
            // Only log text-based content types
            if (isLoggableContentType(contentType)) {
                String body = getContentAsString(content, request.getCharacterEncoding());
                
                if (body != null && !body.isEmpty()) {
                    log.debug("\n┌─────────────────────────────────────────────────────────────────────────┐");
                    log.debug("│                          REQUEST BODY                                   │");
                    log.debug("├─────────────────────────────────────────────────────────────────────────┤");
                    log.debug("│ URI: {} {}", request.getMethod(), request.getRequestURI());
                    log.debug("│ Content-Type: {}", contentType);
                    log.debug("├─────────────────────────────────────────────────────────────────────────┤");
                    
                    // Truncate if too long
                    if (body.length() > MAX_PAYLOAD_LENGTH) {
                        log.debug("│ {}", body.substring(0, MAX_PAYLOAD_LENGTH));
                        log.debug("│ ... [TRUNCATED - {} more bytes]", body.length() - MAX_PAYLOAD_LENGTH);
                    } else {
                        // Log body line by line with proper formatting
                        String[] lines = body.split("\n");
                        for (String line : lines) {
                            log.debug("│ {}", line);
                        }
                    }
                    
                    log.debug("└─────────────────────────────────────────────────────────────────────────┘\n");
                }
            }
        }
    }

    private void logResponseBody(ContentCachingResponseWrapper response) {
        byte[] content = response.getContentAsByteArray();
        
        if (content.length > 0) {
            String contentType = response.getContentType();
            
            // Only log text-based content types
            if (isLoggableContentType(contentType)) {
                String body = getContentAsString(content, response.getCharacterEncoding());
                
                if (body != null && !body.isEmpty()) {
                    log.debug("\n┌─────────────────────────────────────────────────────────────────────────┐");
                    log.debug("│                          RESPONSE BODY                                  │");
                    log.debug("├─────────────────────────────────────────────────────────────────────────┤");
                    log.debug("│ Status: {}", response.getStatus());
                    log.debug("│ Content-Type: {}", contentType);
                    log.debug("├─────────────────────────────────────────────────────────────────────────┤");
                    
                    // Truncate if too long
                    if (body.length() > MAX_PAYLOAD_LENGTH) {
                        log.debug("│ {}", body.substring(0, MAX_PAYLOAD_LENGTH));
                        log.debug("│ ... [TRUNCATED - {} more bytes]", body.length() - MAX_PAYLOAD_LENGTH);
                    } else {
                        // Log body line by line with proper formatting
                        String[] lines = body.split("\n");
                        for (String line : lines) {
                            log.debug("│ {}", line);
                        }
                    }
                    
                    log.debug("└─────────────────────────────────────────────────────────────────────────┘\n");
                }
            }
        }
    }

    private boolean isLoggableContentType(String contentType) {
        if (contentType == null) {
            return false;
        }
        
        return contentType.contains("json") ||
               contentType.contains("xml") ||
               contentType.contains("text") ||
               contentType.contains("form");
    }

    private String getContentAsString(byte[] content, String encoding) {
        try {
            return new String(content, encoding != null ? encoding : "UTF-8");
        } catch (UnsupportedEncodingException e) {
            log.error("Error converting content to string", e);
            return null;
        }
    }

    private boolean isExcluded(String path) {
        return EXCLUDED_PATH_PREFIXES.stream().anyMatch(path::startsWith);
    }
}
