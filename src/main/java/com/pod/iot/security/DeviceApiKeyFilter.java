package com.pod.iot.security;

import com.pod.iot.device.DeviceKeys;
import com.pod.iot.device.DeviceRepository;
import com.pod.iot.device.DevicePrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Looks up the device by the hash of the X-Device-Key header.
 * A missing or unknown key leaves the request unauthenticated, and Spring Security then answers 401.
 */
class DeviceApiKeyFilter extends OncePerRequestFilter {

    static final String HEADER = "X-Device-Key";

    private final DeviceRepository devices;

    DeviceApiKeyFilter(DeviceRepository devices) {
        this.devices = devices;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String apiKey = request.getHeader(HEADER);
        if (apiKey != null && !apiKey.isBlank()) {
            devices.findByApiKeyHash(DeviceKeys.hash(apiKey)).ifPresent(DeviceApiKeyFilter::authenticate);
        }
        chain.doFilter(request, response);
    }

    private static void authenticate(DevicePrincipal device) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                device, null, List.of(new SimpleGrantedAuthority("ROLE_DEVICE"))));
        SecurityContextHolder.setContext(context);
    }
}
