package com.jeevantech.payroll.config;

import com.jeevantech.payroll.audit.ActorTaggingDataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

/** Makes every database connection tell the change log who is using it. */
@Configuration
public class ChangeLogConfig {

    @Bean
    public static BeanPostProcessor actorTaggingDataSourcePostProcessor() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof DataSource dataSource && !(bean instanceof ActorTaggingDataSource)) {
                    return new ActorTaggingDataSource(dataSource);
                }
                return bean;
            }
        };
    }
}
