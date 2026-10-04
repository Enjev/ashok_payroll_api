package com.jeevantech.payroll.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;

/**
 * Per-request principal lookup for the JWT filter.
 *
 * The filter used to run two queries (user, then authority names) on every authenticated request,
 * which is a fixed cost on every endpoint. The principal is held here for a few seconds instead.
 * The TTL is a backstop: user and role/permission edits call evict/evictAll, so they take effect at once.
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

    /**
     * Drops one user's cached principal (deactivate, lock, role change). Inside a transaction the
     * eviction runs after commit: evicting earlier would let a concurrent request reload the old
     * row and re-cache it for another {@link #TTL}.
     */
    public void evict(String username) {
        if (username == null) {
            return;
        }
        afterCommit(() -> cache.invalidate(username));
    }

    /** Drops every cached principal (role or permission matrix edits affect an unknown set of users). */
    public void evictAll() {
        afterCommit(cache::invalidateAll);
    }

    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    action.run(); // also on rollback: harmless, the next request just reloads
                }
            });
        } else {
            action.run();
        }
    }
}
