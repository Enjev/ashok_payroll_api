package com.jeevantech.payroll.config;

import org.hibernate.envers.AuditReader;
import org.hibernate.envers.AuditReaderFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * Hibernate Envers configuration for audit trail.
 * 
 * Entities annotated with @Audited will have their changes tracked
 * in separate _AUD tables with revision history.
 * 
 * Tables created:
 * - REVINFO: Revision metadata (timestamp, user)
 * - <entity>_AUD: Historical snapshots for each audited entity
 */
@Configuration
public class EnversConfig {

    @PersistenceContext
    private EntityManager entityManager;

    /**
     * AuditReader bean for querying historical data.
     */
    @Bean
    public AuditReader auditReader() {
        return AuditReaderFactory.get(entityManager);
    }
}

