package com.jeevantech.payroll.security;

import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * Thin service that wraps session-version DB lookups with a Caffeine cache.
 *
 * Why a separate service?
 * Spring's @Cacheable proxy works at the Spring bean boundary — self-calls
 * within the same bean bypass the proxy. Separating the cache into its own
 * @Service ensures the cache advice is always applied.
 *
 * Cache spec: maximumSize=1000, expireAfterWrite=30 minutes, as built in CacheConfig (the
 * spring.cache.caffeine.spec in application.yml is not used because CacheConfig defines the CacheManager)
 *
 * Eviction policy:
 *   - On login: evictForUser() is called immediately after incrementSessionVersion(),
 *     so the next request fetches the new version from DB and re-warms the cache.
 *   - After the 30 minute TTL: entry expires naturally — next read hits DB once and re-warms.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionVersionCacheService {

    private final AuthUserRepository userRepository;

    /**
     * Returns the current session version for a user.
     * First call hits the DB; subsequent calls within 30 minutes are served from memory.
     *
     * @param userId the user to look up
     * @return the current sessionVersion, or null if the user doesn't exist
     */
    @Cacheable(value = "session-versions", key = "#userId")
    public Integer getSessionVersion(Integer userId) {
        log.debug("Cache miss — loading session version from DB for userId={}", userId);
        return userRepository.findSessionVersionByUserId(userId).orElse(null);
    }

    /**
     * Evicts the cached session version for a user.
     * Must be called immediately after incrementSessionVersion() in AuthService.login()
     * so the filter picks up the new version on the very next request.
     *
     * @param userId the user whose cache entry should be evicted
     */
    @CacheEvict(value = "session-versions", key = "#userId")
    public void evictForUser(Integer userId) {
        log.debug("Cache evicted for userId={}", userId);
    }
}
