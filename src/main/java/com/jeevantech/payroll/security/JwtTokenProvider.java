package com.jeevantech.payroll.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

@Slf4j
@Component
public class JwtTokenProvider {

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    @Value("${app.jwt.expiration-ms}")
    private long jwtExpirationMs;

    @Value("${app.jwt.refresh-expiration-ms:604800000}") // 7 days default
    private long refreshExpirationMs;

    private SecretKey key;

    @PostConstruct
    public void init() {
        this.key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
    }

    public String generateToken(Authentication authentication) {
        UserPrincipal userPrincipal = (UserPrincipal) authentication.getPrincipal();
        return generateAccessToken(userPrincipal.getUsername(),
                                   userPrincipal.getUserId().longValue(),
                                   userPrincipal.getEmpNo(),
                                   authentication,
                                   userPrincipal.getSessionVersion());
    }

    public String generatePreAuthToken(String username, Long userId) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + 5 * 60 * 1000); // 5 minutes validity

        return Jwts.builder()
                .subject(username)
                .claim("userId", userId)
                .claim("type", "pre_auth")
                .issuedAt(now)
                .expiration(expiryDate)
                .signWith(key)
                .compact();
    }

    public boolean isPreAuthToken(String token) {
        try {
            Claims claims = getClaimsFromToken(token);
            return "pre_auth".equals(claims.get("type", String.class));
        } catch (Exception ex) {
            return false;
        }
    }

    public String generateAccessToken(String username, Long userId, String empNo, Authentication authentication, Integer sessionVersion) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + jwtExpirationMs);

        // No authorities claim. Every request reloads the user's authorities from the database
        // (JwtAuthenticationFilter -> CustomUserDetailsService), so a copy in the token was never
        // read — and it grew with the permission catalogue: 416 permissions made the token 12 KB,
        // over Tomcat's 8 KB header limit, and every request after login failed with 400.
        return Jwts.builder()
                .subject(username)
                .claim("userId", userId)
                .claim("empNo", empNo)
                .claim("type", "access")
                .claim("sessionVersion", sessionVersion)   // ← session version embedded
                .issuedAt(now)
                .expiration(expiryDate)
                .signWith(key)
                .compact();
    }

    public String generateRefreshToken(String username, Long userId, Integer sessionVersion) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + refreshExpirationMs);

        return Jwts.builder()
                .subject(username)
                .claim("userId", userId)
                .claim("type", "refresh")
                .claim("sessionVersion", sessionVersion)   // ← validate version on refresh too
                .issuedAt(now)
                .expiration(expiryDate)
                .signWith(key)
                .compact();
    }

    public String getUsernameFromToken(String token) {
        Claims claims = getClaimsFromToken(token);
        return claims.getSubject();
    }

    public Long getUserIdFromToken(String token) {
        Claims claims = getClaimsFromToken(token);
        return claims.get("userId", Long.class);
    }

    public String getEmpNoFromToken(String token) {
        Claims claims = getClaimsFromToken(token);
        return claims.get("empNo", String.class);
    }

    public String getTokenType(String token) {
        Claims claims = getClaimsFromToken(token);
        return claims.get("type", String.class);
    }

    /**
     * Extracts the sessionVersion claim from an access or refresh token.
     * Returns null if the claim is absent (e.g. tokens issued before this feature was deployed).
     * A null value is treated as a version mismatch by the filter → forces re-login.
     */
    public Integer getSessionVersionFromToken(String token) {
        Claims claims = getClaimsFromToken(token);
        return claims.get("sessionVersion", Integer.class);
    }

    private Claims getClaimsFromToken(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public boolean validateToken(String authToken) {
        try {
            Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(authToken);
            return true;
        } catch (SecurityException ex) {
            log.error("Invalid JWT signature");
        } catch (MalformedJwtException ex) {
            log.error("Invalid JWT token");
        } catch (ExpiredJwtException ex) {
            log.error("Expired JWT token");
        } catch (UnsupportedJwtException ex) {
            log.error("Unsupported JWT token");
        } catch (IllegalArgumentException ex) {
            log.error("JWT claims string is empty");
        }
        return false;
    }

    public boolean validateRefreshToken(String token) {
        try {
            Claims claims = getClaimsFromToken(token);
            String tokenType = claims.get("type", String.class);
            return "refresh".equals(tokenType);
        } catch (Exception ex) {
            log.error("Invalid refresh token", ex);
            return false;
        }
    }

    public long getAccessTokenExpirationMs() {
        return jwtExpirationMs;
    }

    public long getRefreshTokenExpirationMs() {
        return refreshExpirationMs;
    }

    /**
     * Generate a device-scoped JWT token for attendance kiosk devices.
     */
    public String generateDeviceToken(String deviceUsername, Long deviceId, Integer branchId) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + jwtExpirationMs);

        return Jwts.builder()
                .subject(deviceUsername)
                .claim("deviceId", deviceId)
                .claim("branchId", branchId)
                .claim("type", "device")
                .claim("authorities", "DEVICE_KIOSK")
                .issuedAt(now)
                .expiration(expiryDate)
                .signWith(key)
                .compact();
    }

    public Long getDeviceIdFromToken(String token) {
        Claims claims = getClaimsFromToken(token);
        return claims.get("deviceId", Long.class);
    }

    public boolean isDeviceToken(String token) {
        try {
            Claims claims = getClaimsFromToken(token);
            return "device".equals(claims.get("type", String.class));
        } catch (Exception ex) {
            return false;
        }
    }
}

