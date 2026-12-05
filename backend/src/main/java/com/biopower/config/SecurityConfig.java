// PURPOSE: Spring Boot security configuration for SWARM.

package com.biopower.config;

import com.biopower.security.ApiKeyAuthenticationFilter;
import com.biopower.security.CustomAccessDeniedHandler;
import com.biopower.security.DeviceAuthenticationFilter;
import com.biopower.security.IngestRateLimitFilter;
import com.biopower.security.JwtAuthenticationEntryPoint;
import com.biopower.security.JwtAuthenticationFilter;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.http.HttpMethod;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.authorization.AuthorizationDecision;

import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;

import org.springframework.security.core.userdetails.UserDetailsService;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationEntryPoint entryPoint;

    private final CustomAccessDeniedHandler accessDeniedHandler;

    private final JwtAuthenticationFilter jwtFilter;

    private final ApiKeyAuthenticationFilter
            apiKeyAuthenticationFilter;

    private final DeviceAuthenticationFilter
            deviceAuthenticationFilter;

    private final IngestRateLimitFilter
            ingestRateLimitFilter;

    private final UserDetailsService userDetailsService;

    @Value("${biopower.cors.allowed-origins}")
    private String allowedOrigins;

    @Value("${biopower.cors.allow-any-http-origin:true}")
    private boolean allowAnyHttpOrigin;

    @Bean
    public PasswordEncoder passwordEncoder() {

        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public DaoAuthenticationProvider authenticationProvider() {

        DaoAuthenticationProvider provider =
                new DaoAuthenticationProvider();

        provider.setUserDetailsService(userDetailsService);

        provider.setPasswordEncoder(passwordEncoder());

        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration config
    ) throws Exception {

        return config.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain filterChain(
            HttpSecurity http
    ) throws Exception {

        http

                .csrf(AbstractHttpConfigurer::disable)

                .cors(cors ->
                        cors.configurationSource(
                                corsConfigurationSource()
                        )
                )

                .exceptionHandling(ex -> ex

                        .authenticationEntryPoint(entryPoint)

                        .accessDeniedHandler(accessDeniedHandler)
                )

                .sessionManagement(session ->
                        session.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .authorizeHttpRequests(auth -> auth

                        // CORS preflight.

                        .requestMatchers(
                                HttpMethod.OPTIONS,
                                "/**"
                        ).permitAll()

                        // Health and authentication.

                        .requestMatchers(
                                "/health"
                        ).permitAll()

                        .requestMatchers(
                                "/auth/me",
                                "/auth/change-password"
                        ).authenticated()

                        .requestMatchers(
                                "/auth/**"
                        ).permitAll()

                        // Hardware commissioning.
                        // Tenant-level authorized users only.

                        .requestMatchers(
                                "/technician/**"
                        ).hasAnyRole(
                                "TECHNICIAN",
                                "SUPER_ADMIN"
                        )

                        // Global hardware manufacturing and inventory.
                        // Only platform-level Control Center Admins.

                        .requestMatchers(
                                "/admin/hardware",
                                "/admin/hardware/**"
                        ).hasRole("CONTROL_CENTER_ADMIN")

                        // Existing IoT ingestion endpoints.

                        .requestMatchers(
                                HttpMethod.POST,
                                "/iot/data"
                        ).permitAll()

                        .requestMatchers(
                                HttpMethod.POST,
                                "/iot/batch"
                        ).permitAll()

                        // Existing Control Center permissions.

                        .requestMatchers(
                                "/control-center/**"
                        ).hasRole("CONTROL_CENTER_ADMIN")

                        // Existing partner API authentication.

                        .requestMatchers(
                                "/partner/v1/**"
                        ).authenticated()

                        .requestMatchers(
                                "/admin/partner/**"
                        ).hasRole("SUPER_ADMIN")

                        // Existing administrative permissions.

                        .requestMatchers(
                                "/admin/**"
                        ).hasAnyRole(
                                "SUPER_ADMIN",
                                "CONTROL_CENTER_ADMIN"
                        )

                        // Existing plant permissions.

                        .requestMatchers(
                                HttpMethod.POST,
                                "/plants/**"
                        ).hasAnyRole(
                                "SUPER_ADMIN",
                                "PLANT_ADMIN"
                        )

                        .requestMatchers(
                                HttpMethod.PUT,
                                "/plants/**"
                        ).hasAnyRole(
                                "SUPER_ADMIN",
                                "PLANT_ADMIN"
                        )

                        .requestMatchers(
                                HttpMethod.DELETE,
                                "/plants/**"
                        ).hasRole("SUPER_ADMIN")

                        // Existing user-management permissions.

                        .requestMatchers(
                                "/users/**"
                        ).hasAnyRole(
                                "SUPER_ADMIN",
                                "PLANT_ADMIN"
                        )

                        .requestMatchers(
                                "/settings/**"
                        ).hasRole("SUPER_ADMIN")

                        .requestMatchers(
                                "/main-control/**"
                        ).hasRole("SUPER_ADMIN")

                        // Existing PLC operation permissions.

                        .requestMatchers(
                                "/plc/**"
                        ).hasRole("SUPER_ADMIN")

                        // Preserve existing authenticated access,
                        // except for Technician accounts.

                        .anyRequest().access(
                                (authentication, context) -> {

                                    var current =
                                            authentication.get();

                                    boolean allowed =
                                            current != null

                                            && current.isAuthenticated()

                                            && !(current instanceof
                                                    AnonymousAuthenticationToken)

                                            && current.getAuthorities()
                                                    .stream()
                                                    .noneMatch(authority ->
                                                            "ROLE_TECHNICIAN"
                                                                    .equals(
                                                                            authority.getAuthority()
                                                                    )
                                                    );

                                    return new AuthorizationDecision(
                                            allowed
                                    );
                                }
                        )
                )

                .authenticationProvider(
                        authenticationProvider()
                )

                .addFilterBefore(
                        ingestRateLimitFilter,
                        UsernamePasswordAuthenticationFilter.class
                )

                .addFilterBefore(
                        deviceAuthenticationFilter,
                        UsernamePasswordAuthenticationFilter.class
                )

                .addFilterBefore(
                        apiKeyAuthenticationFilter,
                        UsernamePasswordAuthenticationFilter.class
                )

                .addFilterBefore(
                        jwtFilter,
                        UsernamePasswordAuthenticationFilter.class
                );

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration config =
                new CorsConfiguration();

        List<String> origins =
                CorsOriginPatterns.build(
                        allowedOrigins,
                        allowAnyHttpOrigin
                );

        config.setAllowedOriginPatterns(origins);

        config.setAllowedMethods(
                List.of(
                        "GET",
                        "POST",
                        "PUT",
                        "DELETE",
                        "PATCH",
                        "OPTIONS"
                )
        );

        config.setAllowedHeaders(
                List.of("*")
        );

        config.setExposedHeaders(
                List.of("Authorization")
        );

        config.setAllowCredentials(true);

        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration(
                "/**",
                config
        );

        return source;
    }
}
