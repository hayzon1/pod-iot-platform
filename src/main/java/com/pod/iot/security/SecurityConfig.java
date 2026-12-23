package com.pod.iot.security;

import com.pod.iot.config.AppProperties;
import com.pod.iot.device.DevicePrincipal;
import com.pod.iot.device.DeviceRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

@Configuration
class SecurityConfig {

    /** Devices sending telemetry. Only a device key works here, a user token does not. */
    @Bean
    @Order(1)
    SecurityFilterChain deviceChain(HttpSecurity http, SecurityErrorWriter errors, DeviceRepository devices,
                                    RateLimiter limiter, AppProperties properties) throws Exception {
        return http
                .securityMatcher("/api/v1/devices/*/telemetry")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(new DeviceApiKeyFilter(devices), AuthorizationFilter.class)
                .addFilterAfter(new RateLimitFilter("telemetryRateLimit", limiter, errors, properties.rateLimit().telemetryPerMinute(),
                        SecurityConfig::deviceKey), DeviceApiKeyFilter.class)
                // Slows down guessing of device keys, so a flood of bad keys cannot hammer the database
                .addFilterAfter(new RateLimitFilter("deviceAuthRateLimit", limiter, errors, properties.rateLimit().authPerMinute(),
                        SecurityConfig::failedDeviceKey), DeviceApiKeyFilter.class)
                .authorizeHttpRequests(auth -> auth.anyRequest().hasRole("DEVICE"))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(errors)
                        .accessDeniedHandler(errors))
                .build();
    }

    /** Dashboard users, authenticated with a JWT. VIEWER can read, ADMIN can also write. */
    @Bean
    @Order(2)
    SecurityFilterChain userChain(HttpSecurity http, SecurityErrorWriter errors, RateLimiter limiter,
                                  AppProperties properties) throws Exception {
        return http
                // No cookies are used, so there is no session for a CSRF attack to ride on.
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Slows down password guessing
                .addFilterBefore(new RateLimitFilter("loginRateLimit", limiter, errors, properties.rateLimit().authPerMinute(),
                        SecurityConfig::loginKey), BearerTokenAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/auth/**", "/actuator/health/**", "/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/**").hasAnyRole("ADMIN", "VIEWER")
                        .anyRequest().hasRole("ADMIN"))
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(roleConverter()))
                        .authenticationEntryPoint(errors)
                        .accessDeniedHandler(errors))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(errors)
                        .accessDeniedHandler(errors))
                .build();
    }

    private static String deviceKey(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof DevicePrincipal device
                ? "device:" + device.id() : null;
    }

    /** Requests without a valid device key are counted per IP address. */
    private static String failedDeviceKey(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean isDevice = authentication != null && authentication.getPrincipal() instanceof DevicePrincipal;
        return isDevice ? null : "device-auth:" + request.getRemoteAddr();
    }

    private static String loginKey(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/api/v1/auth/") ? "auth:" + request.getRemoteAddr() : null;
    }

    private static JwtAuthenticationConverter roleConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("role");
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }
}
