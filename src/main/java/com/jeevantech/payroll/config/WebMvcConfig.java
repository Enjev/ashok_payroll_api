 package com.jeevantech.payroll.config;

import com.jeevantech.payroll.interceptor.RequestLoggingInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final RequestLoggingInterceptor requestLoggingInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(requestLoggingInterceptor)
                .addPathPatterns("/api/**") // Log all API requests
                .excludePathPatterns(
                        "/actuator/**",     // Exclude actuator endpoints
                        "/swagger-ui/**",   // Exclude Swagger UI
                        "/v3/api-docs/**"   // Exclude API docs
                );
    }
}

