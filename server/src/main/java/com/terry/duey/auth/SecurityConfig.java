package com.terry.duey.auth;

import com.terry.duey.config.DueyProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {
    @Bean
    @Order(1)
    SecurityFilterChain apiSecurityFilterChain(
            HttpSecurity http,
            JwtAuthenticationFilter jwtAuthenticationFilter,
            CorsConfigurationSource corsConfigurationSource)
            throws Exception {
        return http.securityMatcher("/api/v1/**")
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .exceptionHandling(
                        exceptionHandling ->
                                exceptionHandling.authenticationEntryPoint(
                                        (request, response, exception) ->
                                                response.sendError(
                                                        HttpStatus.UNAUTHORIZED.value())))
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .addFilterBefore(
                        jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain securityFilterChain(
            HttpSecurity http, JwtAuthenticationFilter jwtAuthenticationFilter) throws Exception {
        return http.csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(
                        auth ->
                                auth.requestMatchers("/api/auth/google")
                                        .permitAll()
                                        .requestMatchers(
                                                "/v3/api-docs/**",
                                                "/swagger-ui/**",
                                                "/swagger-ui.html")
                                        .permitAll()
                                        .anyRequest()
                                        .authenticated())
                .addFilterBefore(
                        jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    JwtAuthenticationFilter jwtAuthenticationFilter(
            JwtService jwtService, Environment environment, DueyProperties dueyProperties) {
        boolean debugProfile = Arrays.asList(environment.getActiveProfiles()).contains("debug");
        return new JwtAuthenticationFilter(
                jwtService,
                debugProfile && dueyProperties.auth().debugImplicitAuthEnabled(),
                dueyProperties.auth().debugUserId());
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(DueyProperties dueyProperties) {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> allowedOrigins = allowedOrigins(dueyProperties);
        if (!allowedOrigins.isEmpty()) {
            configuration.setAllowedOrigins(allowedOrigins);
            configuration.setAllowedMethods(List.of("GET", "POST", "PATCH", "DELETE", "OPTIONS"));
            configuration.setAllowedHeaders(
                    List.of("Authorization", "Content-Type", "Idempotency-Key"));
            configuration.setExposedHeaders(List.of("Location"));
        }

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/v1/**", configuration);
        return source;
    }

    private List<String> allowedOrigins(DueyProperties dueyProperties) {
        if (dueyProperties.web() == null
                || dueyProperties.web().allowedOrigins() == null
                || dueyProperties.web().allowedOrigins().isBlank()) {
            return List.of();
        }
        return Arrays.stream(dueyProperties.web().allowedOrigins().split(","))
                .map(String::trim)
                .filter(origin -> !origin.isBlank())
                .toList();
    }

    static class JwtAuthenticationFilter extends OncePerRequestFilter {
        private final JwtService jwtService;
        private final boolean debugAuthEnabled;
        private final String debugUserId;

        JwtAuthenticationFilter(
                JwtService jwtService, boolean debugAuthEnabled, String debugUserId) {
            this.jwtService = jwtService;
            this.debugAuthEnabled = debugAuthEnabled;
            this.debugUserId = debugUserId;
        }

        @Override
        protected void doFilterInternal(
                HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
                throws ServletException, IOException {
            String header = request.getHeader("Authorization");
            if (header != null && header.startsWith("Bearer ")) {
                jwtService
                        .parseUserId(header.substring("Bearer ".length()))
                        .ifPresent(
                                userId ->
                                        SecurityContextHolder.getContext()
                                                .setAuthentication(
                                                        new UsernamePasswordAuthenticationToken(
                                                                new UserPrincipal(userId),
                                                                null,
                                                                null)));
            } else if (debugAuthEnabled && debugUserId != null && !debugUserId.isBlank()) {
                SecurityContextHolder.getContext()
                        .setAuthentication(
                                new UsernamePasswordAuthenticationToken(
                                        new UserPrincipal(debugUserId), null, null));
            }
            filterChain.doFilter(request, response);
        }
    }
}
