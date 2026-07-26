package com.jeevantech.payroll.service.system;

import com.jeevantech.payroll.config.CacheConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * Service for managing application caches.
 * Provides manual cache invalidation and statistics.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CacheManagementService {

    private final CacheManager cacheManager;

    /**
     * Invalidate all caches.
     */
    public void invalidateAllCaches() {
        log.info("Invalidating all caches");
        Collection<String> cacheNames = cacheManager.getCacheNames();
        cacheNames.forEach(cacheName -> {
            var cache = cacheManager.getCache(cacheName);
            if (cache != null) {
                cache.clear();
                log.debug("Cleared cache: {}", cacheName);
            }
        });
        log.info("All {} caches invalidated", cacheNames.size());
    }

    /**
     * Invalidate a specific cache by name.
     */
    public boolean invalidateCache(String cacheName) {
        log.info("Invalidating cache: {}", cacheName);
        var cache = cacheManager.getCache(cacheName);
        if (cache != null) {
            cache.clear();
            log.info("Cache {} invalidated", cacheName);
            return true;
        }
        log.warn("Cache {} not found", cacheName);
        return false;
    }

    /**
     * Get cache names.
     */
    public Collection<String> getCacheNames() {
        return cacheManager.getCacheNames();
    }

    /**
     * Get cache statistics (if available).
     */
    public Map<String, Object> getCacheStats() {
        Map<String, Object> stats = new HashMap<>();
        cacheManager.getCacheNames().forEach(cacheName -> {
            var cache = cacheManager.getCache(cacheName);
            if (cache != null) {
                var nativeCache = cache.getNativeCache();
                if (nativeCache instanceof com.github.benmanes.caffeine.cache.Cache<?, ?> caffeineCache) {
                    var cacheStats = caffeineCache.stats();
                    Map<String, Object> cacheInfo = new HashMap<>();
                    cacheInfo.put("size", caffeineCache.estimatedSize());
                    cacheInfo.put("hitCount", cacheStats.hitCount());
                    cacheInfo.put("missCount", cacheStats.missCount());
                    cacheInfo.put("hitRate", String.format("%.2f%%", cacheStats.hitRate() * 100));
                    cacheInfo.put("evictionCount", cacheStats.evictionCount());
                    stats.put(cacheName, cacheInfo);
                }
            }
        });
        return stats;
    }

    // ==================== Auto-Evict Methods ====================
    // These are called by entity services on create/update/delete

    @CacheEvict(value = {CacheConfig.CACHE_LOOKUPS, CacheConfig.CACHE_LOOKUP_BY_CATEGORY}, allEntries = true)
    public void evictLookupCaches() {
        log.debug("Evicted lookup caches");
    }

    @CacheEvict(value = {CacheConfig.CACHE_COMPANIES}, allEntries = true)
    public void evictCompanyCaches() {
        log.debug("Evicted company caches");
    }

    @CacheEvict(value = {CacheConfig.CACHE_BRANCHES, CacheConfig.CACHE_BRANCHES_BY_COMPANY}, allEntries = true)
    public void evictBranchCaches() {
        log.debug("Evicted branch caches");
    }

    @CacheEvict(value = {CacheConfig.CACHE_SHIFTS}, allEntries = true)
    public void evictShiftCaches() {
        log.debug("Evicted shift caches");
    }

    @CacheEvict(value = {CacheConfig.CACHE_LEAVE_TYPES}, allEntries = true)
    public void evictLeaveTypeCaches() {
        log.debug("Evicted leave type caches");
    }

    @CacheEvict(value = {CacheConfig.CACHE_HOLIDAYS}, allEntries = true)
    public void evictHolidayCaches() {
        log.debug("Evicted holiday caches");
    }

    @CacheEvict(value = {CacheConfig.CACHE_GEO_TREE}, allEntries = true)
    public void evictGeoTreeCaches() {
        log.debug("Evicted geo tree caches");
    }

    @CacheEvict(value = {CacheConfig.CACHE_EDU_TREE}, allEntries = true)
    public void evictEduTreeCaches() {
        log.debug("Evicted edu tree caches");
    }

    @CacheEvict(value = {CacheConfig.CACHE_BANK_BRANCH}, allEntries = true)
    public void evictBankBranchCaches() {
        log.debug("Evicted bank branch caches");
    }
}

