package com.jeevantech.payroll.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;

/**
 * Authenticates the Windows eSSL Sync Agent via a pre-shared API key.
 *
 * The sync agent sends all requests to POST /api/v1/attendance/sync
 * with the header:
 *   X-Sync-Agent-Key: <secret configured in application.yml>
 *
 * When valid, this filter grants SYNC_AGENT authority, which is the only
 * authority required by the sync endpoint. Regular user JWTs and device
 * JWTs do NOT have this authority, keeping the endpoint isolated.
 */
@Slf4j
@Component
public class SyncAgentAuthFilter extends OncePerRequestFilter {

    private static final String SYNC_KEY_HEADER = "X-Sync-Agent-Key";
    private static final String SYNC_PATH = "/api/v1/attendance/sync";

    @Value("${sync.agent.api-key:}")
    private String syncAgentApiKey;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // Apply this filter to the sync endpoint and all sub-paths (/health, /status)
        return !request.getRequestURI().startsWith(SYNC_PATH);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        // Skip if already authenticated (JWT takes precedence)
        if (SecurityContextHolder.getContext().getAuthentication() != null
                && SecurityContextHolder.getContext().getAuthentication().isAuthenticated()) {
            filterChain.doFilter(request, response);
            return;
        }

        String providedKey = request.getHeader(SYNC_KEY_HEADER);

        if (!StringUtils.hasText(syncAgentApiKey)) {
            log.warn("SYNC_AGENT: sync.agent.api-key is not configured. Rejecting sync request.");
            rejectUnauthorized(response, "Sync agent API key is not configured on the server.");
            return;
        }

        if (!StringUtils.hasText(providedKey)
                || !MessageDigest.isEqual(
                        providedKey.getBytes(StandardCharsets.UTF_8),
                        syncAgentApiKey.getBytes(StandardCharsets.UTF_8))) {
            log.warn("SYNC_AGENT: Invalid or missing X-Sync-Agent-Key from IP={}", request.getRemoteAddr());
            rejectUnauthorized(response, "Invalid sync agent key.");
            return;
        }

        log.debug("SYNC_AGENT: Authenticated sync agent from IP={}", request.getRemoteAddr());

        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                "sync-agent",
                null,
                Collections.singletonList(new SimpleGrantedAuthority("SYNC_AGENT"))
        );
        SecurityContextHolder.getContext().setAuthentication(auth);

        filterChain.doFilter(request, response);
    }

    private void rejectUnauthorized(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(
                "{\"status\":\"error\",\"message\":\"" + message + "\"}"
        );
    }
}
