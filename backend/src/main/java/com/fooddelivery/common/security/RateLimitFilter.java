package com.fooddelivery.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Simple in-memory rate limiter for auth endpoints.
 * Uses a sliding window algorithm with per-IP tracking.
 * 
 * NOTE: For production scale, replace with Redis-backed implementation (Bucket4j/Resilience4j).
 */
@Slf4j
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    // Configuration: endpoint -> (maxRequests, windowSeconds)
    private static final Map<String, RateLimitConfig> LIMITS = Map.of(
        "/api/v1/auth/login", new RateLimitConfig(5, 60),      // 5 req/min
        "/api/v1/auth/register", new RateLimitConfig(3, 60),   // 3 req/min
        "/api/v1/auth/logout", new RateLimitConfig(10, 60),     // 10 req/min
        "/api/v1/restaurants/*/orders", new RateLimitConfig(10, 60), // 10 orders/min per IP
        "/api/v1/orders/*/verify-payment", new RateLimitConfig(10, 60)
    );

    // In-memory store: ip:endpoint -> request timestamps
    private final Map<String, RequestWindow> requestStore = new ConcurrentHashMap<>();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        
        String path = request.getRequestURI();
        RateLimitConfig config = findMatchingConfig(path);
        
        // No limit configured for this path - pass through
        if (config == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientIp = getClientIp(request);
        String key = clientIp + ":" + path;
        
        RequestWindow window = requestStore.computeIfAbsent(key, k -> new RequestWindow());
        
        synchronized (window) {
            // Clean old entries outside the window
            long cutoff = Instant.now().minusSeconds(config.windowSeconds()).toEpochMilli();
            window.timestamps.removeIf(ts -> ts < cutoff);
            
            if (window.timestamps.size() >= config.maxRequests()) {
                // Rate limited
                long oldest = window.timestamps.peek();
                long retryAfter = TimeUnit.MILLISECONDS.toSeconds(oldest + config.windowSeconds() * 1000L - System.currentTimeMillis());
                
                response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                response.setHeader("Retry-After", String.valueOf(Math.max(1, retryAfter)));
                response.setHeader("X-RateLimit-Limit", String.valueOf(config.maxRequests()));
                response.setHeader("X-RateLimit-Remaining", "0");
                response.setHeader("X-RateLimit-Reset", String.valueOf((oldest + config.windowSeconds() * 1000L) / 1000));
                response.setContentType("application/json");
                response.getWriter().write("{\"error\":\"Too many requests. Please try again later.\"}");
                
                log.warn("Rate limited: IP={}, path={}, count={}/{}", clientIp, path, window.timestamps.size(), config.maxRequests());
                return;
            }
            
            // Allow request
            window.timestamps.add(System.currentTimeMillis());
            
            // Add rate limit headers
            response.setHeader("X-RateLimit-Limit", String.valueOf(config.maxRequests()));
            response.setHeader("X-RateLimit-Remaining", String.valueOf(config.maxRequests() - window.timestamps.size()));
        }
        
        filterChain.doFilter(request, response);
    }

    /**
     * Find matching rate limit config for the given path.
     * Supports wildcard patterns like /api/v1/restaurants/{id}/orders
     */
    private RateLimitConfig findMatchingConfig(String path) {
        // First try exact match
        RateLimitConfig config = LIMITS.get(path);
        if (config != null) {
            return config;
        }
        
        // Then try wildcard patterns
        for (Map.Entry<String, RateLimitConfig> entry : LIMITS.entrySet()) {
            String pattern = entry.getKey();
            if (pattern.contains("*")) {
                // Convert wildcard pattern to regex
                String regex = pattern.replace(".", "\\.").replace("*", "[^/]+");
                if (path.matches(regex)) {
                    return entry.getValue();
                }
            }
        }
        
        return null;
    }

    private String getClientIp(HttpServletRequest request) {
        String xfwd = request.getHeader("X-Forwarded-For");
        if (xfwd != null && !xfwd.isBlank()) {
            return xfwd.split(",")[0].trim();
        }
        String xreal = request.getHeader("X-Real-IP");
        if (xreal != null && !xreal.isBlank()) {
            return xreal;
        }
        return request.getRemoteAddr();
    }

    private record RateLimitConfig(int maxRequests, int windowSeconds) {}
    
    private static class RequestWindow {
        final java.util.concurrent.ConcurrentLinkedQueue<Long> timestamps = new java.util.concurrent.ConcurrentLinkedQueue<>();
    }
}