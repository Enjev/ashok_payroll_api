package com.jeevantech.payroll.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.web.config.PageableHandlerMethodArgumentResolverCustomizer;

/**
 * Pagination configuration.
 * Default page size: 20 items
 * Max page size: 200 items. Full-data screens must use a dedicated export endpoint
 */
@Configuration
public class PaginationConfig {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 200;

    /**
     * Clamp a caller-supplied page size to {@link #MAX_PAGE_SIZE}. Controllers that take a plain
     * {@code size} request parameter (instead of a {@code Pageable}) use this so every list
     * endpoint shares one cap. Values below 1 are returned unchanged so PageRequest rejects them.
     */
    public static int capSize(int size) {
        return Math.min(size, MAX_PAGE_SIZE);
    }

    @Bean
    public PageableHandlerMethodArgumentResolverCustomizer paginationCustomizer() {
        return resolver -> {
            resolver.setOneIndexedParameters(false);  // 0-based page indexing
            resolver.setMaxPageSize(MAX_PAGE_SIZE);   // Max 200 items per page
            resolver.setFallbackPageable(org.springframework.data.domain.PageRequest.of(0, DEFAULT_PAGE_SIZE));
        };
    }
}

