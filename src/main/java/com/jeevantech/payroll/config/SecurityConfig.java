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
import java.util.ArrayList;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@lombok.extern.slf4j.Slf4j
@RequiredArgsConstructor
public class SecurityConfig {

    private final CustomUserDetailsService userDetailsService;
    private final JwtAuthenticationEntryPoint unauthorizedHandler;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final InternalApiKeyFilter internalApiKeyFilter;
    private final com.jeevantech.payroll.filter.SyncAgentAuthFilter syncAgentAuthFilter;

    /** True when the "dev" Spring profile is active. Swagger is public only in dev. */
    @Value("${spring.profiles.active:prod}")
    private String activeProfile;
    @Value("${CORS_ALLOWED_ORIGINS:http://localhost:3000,http://localhost:4200,http://localhost:8081,http://localhost:8082,http://localhost:8083}")
    private String corsAllowedOrigins;

    /** When true, any origin on any port is allowed and CORS_ALLOWED_ORIGINS is ignored. Local/dev use only. */
    @Value("${CORS_ALLOWED_DISABLED:false}")
    private boolean corsAllowedDisabled;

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
        
        if (corsAllowedDisabled) {
            // Patterns, not "*": a literal "*" is rejected when allowCredentials is true.
            log.warn("CORS_ALLOWED_DISABLED=true: accepting requests from ALL origins. Do not use on a public server.");
            configuration.setAllowedOriginPatterns(List.of("*"));
        } else {
            // Parse allowed origins from environment variable or use defaults
            List<String> origins = Arrays.asList(corsAllowedOrigins.split(","));
            configuration.setAllowedOrigins(origins);
        }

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

        // Build the list of always-public paths dynamically.
        // Swagger/API-docs are public only in the 'dev' profile so they are not
        // browsable by anonymous callers in production.
        List<String> publicPaths = new ArrayList<>(Arrays.asList(
            // Auth endpoints — always public
            "/api/v1/auth/login", "/api/v1/auth/verify-2fa", "/api/v1/auth/resend-2fa",
            "/api/v1/auth/signup", "/api/v1/auth/forgot-password",
            "/api/v1/auth/validate-reset-token", "/api/v1/auth/reset-password",
            "/api/v1/auth/refresh",
            "/api/v1/device-auth/**",
            // Biometric machines calling in (eSSL / ZKTeco push). Open to the network by necessity;
            // the service behind them only trusts serial numbers an administrator has approved.
            "/iclock/**", "/cdata", "/getrequest", "/devicecmd", "/querydata", "/registry", "/push", "/ping", "/fdata",
            "/cdata.aspx", "/getrequest.aspx", "/devicecmd.aspx", "/querydata.aspx", "/registry.aspx", "/push.aspx", "/ping.aspx", "/fdata.aspx",
            // Public job board — candidates can browse without login
            "/api/v1/mobile/jobs",
            "/api/v1/mobile/jobs/{id}",
            // Candidate self-service — apply, upload, check status
            "/api/v1/mobile/applications/upload",
            // Actuator health probes (admin actuator is protected below)
            "/actuator/health",
            "/actuator/health/**",
            "/actuator/info",
            // Spring Boot's internal error dispatcher — MUST be public.
            // Without this exemption Spring Security intercepts the internal /error
            // forward and responds with 401 instead of the real error code.
            "/error"
        ));

        // Swagger / API docs — public only in dev
        boolean isDevProfile = Arrays.stream(activeProfile.split(","))
                .map(String::trim)
                .anyMatch("dev"::equalsIgnoreCase);
        if (isDevProfile) {
            publicPaths.add("/v3/api-docs/**");
            publicPaths.add("/swagger-ui/**");
            publicPaths.add("/swagger-ui.html");
        }

        String[] publicPathArray = publicPaths.toArray(String[]::new);

        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(AbstractHttpConfigurer::disable) // CSRF disabled: stateless JWT API — no session cookies are used
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(unauthorizedHandler))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(publicPathArray).permitAll()
                        // POST to /api/v1/mobile/applications is public (candidate submit)
                        .requestMatchers(org.springframework.http.HttpMethod.POST, "/api/v1/mobile/applications").permitAll()
                        // /actuator/health and /actuator/info are public (above); every other
                        // actuator endpoint (metrics, prometheus, ...) needs the SUPER_ADMIN role
                        // (granted as the ROLE_SUPER_ADMIN authority, see UserPrincipal).
                        .requestMatchers("/actuator/**").hasAuthority("ROLE_SUPER_ADMIN")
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
