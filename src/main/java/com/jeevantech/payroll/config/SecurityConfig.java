package com.jeevantech.payroll.config;

import com.jeevantech.payroll.filter.InternalApiKeyFilter;
import com.jeevantech.payroll.security.CustomUserDetailsService;
import com.jeevantech.payroll.security.JwtAuthenticationEntryPoint;
import com.jeevantech.payroll.security.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final CustomUserDetailsService userDetailsService;
    private final JwtAuthenticationEntryPoint unauthorizedHandler;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final InternalApiKeyFilter internalApiKeyFilter;
    private final com.jeevantech.payroll.filter.SyncAgentAuthFilter syncAgentAuthFilter;

    @Value("${CORS_ALLOWED_ORIGINS:http://localhost:3000,http://localhost:4200,http://localhost:8081,http://localhost:8082,http://localhost:8083}")
    private String corsAllowedOrigins;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider(userDetailsService);
        authProvider.setPasswordEncoder(passwordEncoder());
        return authProvider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        
        // Parse allowed origins from environment variable or use defaults
        List<String> origins = Arrays.asList(corsAllowedOrigins.split(","));
        configuration.setAllowedOrigins(origins);
        
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        configuration.setAllowedHeaders(Arrays.asList("Authorization", "Content-Type", "Accept", "X-Requested-With", "X-API-Key"));
        // Content-Disposition must be exposed or the browser hides it from JavaScript: the
        // client and the API sit on different subdomains, so every download is a
        // cross-origin request and only a short safelist of response headers is readable
        // by default. Without this the report and bulk-export downloads could not read the
        // file name the server had chosen and fell back to a generic one — losing the
        // FirstName_EmpNo_Language.pdf convention entirely.
        configuration.setExposedHeaders(Arrays.asList(
                "Authorization", "Content-Type", "Content-Disposition", "X-Total-Count", "x-correlation-id", "Retry-After"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(AbstractHttpConfigurer::disable) // CSRF disabled: stateless JWT API — no session cookies are used
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(unauthorizedHandler))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                            // Auth endpoints — always public
                            "/api/v1/auth/login", "/api/v1/auth/verify-2fa", "/api/v1/auth/resend-2fa", "/api/v1/auth/signup", "/api/v1/auth/forgot-password", "/api/v1/auth/validate-reset-token", "/api/v1/auth/reset-password", "/api/v1/auth/refresh",
                            "/api/v1/device-auth/**",
                            // NOTE: /api/v1/files/** used to be listed here as "File serving —
                            // public". It is not file serving: the only controller on that path
                            // uploads files and mints presigned storage URLs. Public access meant
                            // POST /files/refresh-url would turn any object key into a working
                            // download link for anyone who could reach the API — scanned Aadhaar
                            // cards, bank passbooks, PF forms. It now falls through to
                            // anyRequest().authenticated() below. Nothing legitimate relied on the
                            // exemption: /files/upload already carried @PreAuthorize, the client
                            // sends a Bearer token on both calls, and the public candidate flow has
                            // its own endpoints under /api/v1/mobile/applications.
                            // Public job board — candidates can browse without login
                            "/api/v1/mobile/jobs",
                            "/api/v1/mobile/jobs/{id}",
                            // Candidate self-service — apply, upload, check status
                            "/api/v1/mobile/applications/upload",
                            "/api/v1/mobile/applications/my-status",
                            // Swagger / API docs
                            "/v3/api-docs/**",
                            "/swagger-ui/**",
                            "/swagger-ui.html",
                            // Actuator health probes
                            "/actuator/health",
                            "/actuator/health/**",
                            "/actuator/info",
                            // Spring Boot's internal error dispatcher — MUST be public.
                            // When a handler throws (e.g. ResourceNotFoundException → 404, or a
                            // content-negotiation failure on the payslip PDF endpoint), the
                            // servlet container forwards the request internally to /error so
                            // BasicErrorController can write the structured JSON error body.
                            // Without this exemption Spring Security intercepts that forward,
                            // finds no authenticated principal, and responds with 401 instead of
                            // the real error code — causing the frontend's Axios interceptor to
                            // treat every 4xx/5xx from a binary-response endpoint as a
                            // token-expiry and force-logout the user. Industry standard: any
                            // Spring Boot application with a custom security config should
                            // include /error here (see Spring Security reference docs §9.2).
                            "/error"
                        ).permitAll()
                        // POST to /api/v1/mobile/applications is public (candidate submit)
                        .requestMatchers(org.springframework.http.HttpMethod.POST, "/api/v1/mobile/applications").permitAll()
                        // Admin actuator requires ADMIN authority
                        .requestMatchers("/actuator/**").hasAuthority("ADMIN")
                        // Everything else requires a valid JWT
                        .anyRequest().authenticated());

        http.authenticationProvider(authenticationProvider());
        http.addFilterBefore(jwtAuthenticationFilter,
        UsernamePasswordAuthenticationFilter.class);
        http.addFilterBefore(internalApiKeyFilter,
        JwtAuthenticationFilter.class);
        // Sync agent filter runs before JWT — handles its own path
        http.addFilterBefore(syncAgentAuthFilter,
        JwtAuthenticationFilter.class);

        return http.build();
    }
}
