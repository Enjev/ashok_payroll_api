package com.jeevantech.payroll.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/**
 * Caffeine cache configuration for master data caching.
 * 
 * Cache Strategy:
 * - Master data (lookups, branches, companies, shifts) cached for 30 minutes
 * - Auto-eviction on entity updates via @CacheEvict in services
 * - Manual cache invalidation endpoint available for admin use
 */
@Configuration
@EnableCaching
public class CacheConfig {

    public static final String CACHE_LOOKUPS = "lookups";
    public static final String CACHE_LOOKUP_BY_CATEGORY = "lookupsByCategory";
    public static final String CACHE_COMPANIES = "companies";
    public static final String CACHE_BRANCHES = "branches";
    public static final String CACHE_BRANCHES_BY_COMPANY = "branchesByCompany";
    public static final String CACHE_SHIFTS = "shifts";
    public static final String CACHE_LEAVE_TYPES = "leaveTypes";
    public static final String CACHE_HOLIDAYS = "holidays";
    public static final String CACHE_GEO_TREE = "geoTree";
    public static final String CACHE_EDU_TREE = "eduTree";
    public static final String CACHE_BANK_BRANCH = "bankBranch";
    public static final String CACHE_SESSION_VERSIONS = "session-versions";

    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager cacheManager = new CaffeineCacheManager(
                CACHE_LOOKUPS,
                CACHE_LOOKUP_BY_CATEGORY,
                CACHE_COMPANIES,
                CACHE_BRANCHES,
                CACHE_BRANCHES_BY_COMPANY,
                CACHE_SHIFTS,
                CACHE_LEAVE_TYPES,
                CACHE_HOLIDAYS,
                CACHE_GEO_TREE,
                CACHE_EDU_TREE,
                CACHE_BANK_BRANCH,
                CACHE_SESSION_VERSIONS
        );
        
        cacheManager.setCaffeine(Caffeine.newBuilder()
                .expireAfterWrite(30, TimeUnit.MINUTES)  // 30 minute TTL as requested
                .maximumSize(1000)                        // Max 1000 entries per cache
                .recordStats());                          // Enable statistics for monitoring
        
        return cacheManager;
    }
}

