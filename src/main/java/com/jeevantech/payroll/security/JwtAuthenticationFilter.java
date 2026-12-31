package com.jeevantech.payroll.security;

import com.jeevantech.payroll.util.LoggingUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;

/**
 * JWT Authentication Filter — runs once per request.
 *
 * Validation order:
 *   1. JWT signature & expiry   (tokenProvider.validateToken)
 *   2. Session version           (tokenVersion must match DB value)
 *   3. Load UserDetails & set SecurityContext
 *
 * If the session version mismatches, the filter writes a structured JSON 401
 * with error code SESSION_INVALIDATED and short-circuits the filter chain.
 * The frontend Axios interceptor detects this code and forces a logout redirect.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider          tokenProvider;
    private final CachedUserPrincipalLoader principalLoader;
    private final SessionVersionCacheService sessionVersionCache;
    private final com.jeevantech.payroll.service.auth.UserActivityService userActivityService;

    @Override
    protected void doFilterInternal(HttpServletRequest  request,
                                    HttpServletResponse response,
                                    FilterChain         filterChain) throws ServletException, IOException {
        try {
            String jwt = getJwtFromRequest(request);

            if (StringUtils.hasText(jwt) && tokenProvider.validateToken(jwt)) {

                // ── Step 1: Extract userId from the token ──────────────────
                Long userId = tokenProvider.getUserIdFromToken(jwt);

                // ── Step 1.5: Reject PRE_AUTH tokens for normal API access ──
                if (tokenProvider.isPreAuthToken(jwt)) {
                    log.warn("Attempt to use PRE_AUTH token on standard API endpoint for userId={}", userId);
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    response.setCharacterEncoding("UTF-8");
                    Map<String, String> body = Map.of(
                        "error", "PRE_AUTH_REJECTED",
                        "message", "This token is only valid for 2FA verification."
                    );
                    new ObjectMapper().writeValue(response.getWriter(), body);
                    return; // Short-circuit
                }

                // ── Step 2: Session Version Guard ──────────────────────────
                // Device tokens (kiosk) are exempt — they use a separate auth path
                // and do not participate in the single-session policy.
                if (!tokenProvider.isDeviceToken(jwt)) {
                    Integer tokenVersion = tokenProvider.getSessionVersionFromToken(jwt);
                    Integer dbVersion    = sessionVersionCache.getSessionVersion(Math.toIntExact(userId));

                    if (!Objects.equals(tokenVersion, dbVersion)) {
                        log.warn("SESSION_INVALIDATED — version mismatch for userId={}. " +
                                 "Token version={}, DB version={}",
                                 userId, tokenVersion, dbVersion);
                        writeSessionInvalidatedResponse(response);
                        return; // Short-circuit: do NOT continue filter chain
                    }
                }
                // ───────────────────────────────────────────────────────────

                // ── Step 3: Load user and set SecurityContext ───────────────
                String      username    = tokenProvider.getUsernameFromToken(jwt);
                UserDetails userDetails = principalLoader.load(username);

                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(
                                userDetails, null, userDetails.getAuthorities());
                authentication.setDetails(
                        new WebAuthenticationDetailsSource().buildDetails(request));

                SecurityContextHolder.getContext().setAuthentication(authentication);
                // RequestLoggingFilter runs before sign-in, so the user is named here; it clears the context.
                LoggingUtils.setUserContext(username);
                log.debug("Set authentication for user: {}", username);

                // ── Step 4: Track User Activity ────────────────────────────
                // Asynchronously update the lastActiveAt timestamp to prevent
                // premature session idle timeouts for the Single Active Session policy.
                userActivityService.recordActivity(Math.toIntExact(userId));
            }
        } catch (Exception ex) {
            log.error("Could not set user authentication in security context", ex);
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Writes a structured JSON 401 response that the frontend can distinguish
     * from a generic 401 (e.g. missing token).
     * The error code SESSION_INVALIDATED is matched in api.client.ts.
     */
    private void writeSessionInvalidatedResponse(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");

        Map<String, String> body = Map.of(
            "error",   "SESSION_INVALIDATED",
            "message", "Your session has been terminated because your account signed in on another device. Please log in again."
        );

        new ObjectMapper().writeValue(response.getWriter(), body);
    }

    private String getJwtFromRequest(HttpServletRequest request) {
        // NOTE: the JWT is read from the Authorization header because the clients currently keep it in
        // localStorage, which is readable by any script on the page (XSS risk).
        // Planned fix: issue the token as an httpOnly + Secure + SameSite cookie from the API, read that
        // cookie here instead, and require a CSRF token on state-changing calls. Tracked as a follow-up.
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}
