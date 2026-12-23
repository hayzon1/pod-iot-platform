package com.pod.iot.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.function.Function;

/**
 * Answers 429 when a caller is over its limit. A null key means the request is not limited.
 * Each instance has its own name, because OncePerRequestFilter would otherwise skip a second instance in the same chain.
 */
class RateLimitFilter extends OncePerRequestFilter {

    private final String name;
    private final RateLimiter limiter;
    private final SecurityErrorWriter errors;
    private final int limitPerMinute;
    private final Function<HttpServletRequest, String> callerKey;

    RateLimitFilter(String name, RateLimiter limiter, SecurityErrorWriter errors, int limitPerMinute,
                    Function<HttpServletRequest, String> callerKey) {
        this.name = name;
        this.limiter = limiter;
        this.errors = errors;
        this.limitPerMinute = limitPerMinute;
        this.callerKey = callerKey;
    }

    @Override
    protected String getFilterName() {
        return name;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String key = callerKey.apply(request);
        if (key != null && !limiter.tryAcquire(key, limitPerMinute)) {
            response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(limiter.secondsUntilNextWindow()));
            errors.write(request, response, HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many requests");
            return;
        }
        chain.doFilter(request, response);
    }
}
