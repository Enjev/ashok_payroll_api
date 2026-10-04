package com.jeevantech.payroll.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Per-request principal lookup for the JWT filter.
 *
 * The filter used to run two queries (user, then authority names) on every authenticated request,
 * which is a fixed cost on every endpoint. The principal is held here for a few seconds instead.
 * The TTL is short on purpose: a deactivated account or a changed role takes effect within it.
 * Login and 2FA keep calling {@link CustomUserDetailsService} directly, so they are never served
 * from this cache.
 */
@Component
@RequiredArgsConstructor
public class CachedUserPrincipalLoader {

    private static final Duration TTL = Duration.ofSeconds(30);

    private final CustomUserDetailsService userDetailsService;

    private final Cache<String, UserDetails> cache = Caffeine.newBuilder()
            .expireAfterWrite(TTL)
            .maximumSize(5000)
            .build();

    public UserDetails load(String username) {
        // An unknown or inactive user throws, and a throw is not cached, so it is re-checked next time.
        return cache.get(username, userDetailsService::loadUserByUsername);
    }

    public void evict(String username) {
        cache.invalidate(username);
    }

    public void evictAll() {
        cache.invalidateAll();
    }
}
