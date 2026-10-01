package com.jeevantech.payroll.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.web.config.PageableHandlerMethodArgumentResolverCustomizer;

/**
 * Pagination configuration.
 * Default page size: 20 items
 * Max page size: 100 items
 */
@Configuration
public class PaginationConfig {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 10000;

    @Bean
    public PageableHandlerMethodArgumentResolverCustomizer paginationCustomizer() {
        return resolver -> {
            resolver.setOneIndexedParameters(false);  // 0-based page indexing
            resolver.setMaxPageSize(MAX_PAGE_SIZE);   // Max 100 items per page
            resolver.setFallbackPageable(org.springframework.data.domain.PageRequest.of(0, DEFAULT_PAGE_SIZE));
        };
    }
}

