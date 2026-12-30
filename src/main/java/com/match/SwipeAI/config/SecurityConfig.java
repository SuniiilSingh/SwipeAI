package com.match.SwipeAI.config;

import com.match.SwipeAI.security.JwtAuthFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Public endpoints
                        .requestMatchers(
                                "/",
                                "/terms",
                                "/terms.html",
                                "/terms-of-service",
                                "/privacy",
                                "/privacy.html",
                                "/privacy-policy",
                                "/delete-account",
                                "/delete-account.html",
                                "/data-deletion",
                                "/safety",
                                "/safety.html",
                                "/community-guidelines",
                                "/zero-tolerance",
                                "/safety-rules",
                                "/eula",
                                "/sos/live/**",
                                "/vouch/**",
                                "/index.html",
                                "/*.html",
                                "/v1/auth/**",
                                "/api/v1/auth/**",
                                "/v1/admin/**",
                                "/api/v1/admin/**",
                                "/v1/images/**",
                                "/api/images/**",
                                "/api/v1/images/**",
                                "/uploads/**",
                                "/v1/payments/web/**",
                                "/api/v1/payments/web/**",
                                "/v1/payments/upi/webhook",
                                "/api/v1/payments/upi/webhook",
                                "/v1/payments/cashfree/webhook",
                                "/api/v1/payments/cashfree/webhook",
                                "/v1/payments/store/catalog",
                                "/api/v1/payments/store/catalog",
                                "/v1/safe-date/spots",
                                "/api/v1/safe-date/spots",
                                "/v1/discovery/circles",
                                "/api/v1/discovery/circles",
                                "/v1/discovery/circles/**",
                                "/api/v1/discovery/circles/**",
                                "/v1/support/faqs",
                                "/api/v1/support/faqs",
                                "/v1/system/**",
                                "/api/v1/system/**",
                                "/v1/health",
                                "/api/v1/health",
                                "/health",
                                "/ws/**",
                                "/api/ws/**",
                                "/error"
                        ).permitAll()
                        // Protected endpoints
                        .anyRequest().authenticated()
                )
                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()))
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(List.of(
                "https://blunderr.in",
                "https://www.blunderr.in",
                "https://admin.blunderr.in",
                "https://api.blunderr.in",
                "http://localhost:*",
                "http://127.0.0.1:*"
        ));
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "HEAD"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(Arrays.asList("Authorization", "Content-Type", "X-Total-Count", "X-Server-Time", "X-Admin-Token"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
