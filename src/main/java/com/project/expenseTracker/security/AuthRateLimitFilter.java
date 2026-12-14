package com.project.expenseTracker.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private record Rule(int maxRequests, long windowSeconds) {}

    private static final Map<String, Rule> RULES = Map.of(
            "/api/auth/login", new Rule(15, 300),
            "/api/auth/register", new Rule(5, 600),
            "/api/auth/forgot-password", new Rule(5, 600),
            "/api/auth/resend-verification", new Rule(5, 600),
            "/api/auth/verify-email", new Rule(10, 600),
            "/api/auth/reset-password", new Rule(10, 600)
    );

    private final Map<String, Deque<Instant>> requestWindows = new ConcurrentHashMap<>();

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getServletPath();
        Rule rule = path != null ? RULES.get(path) : null;
        if (rule == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String key = path + ":" + extractClientIp(request);
        if (!allowRequest(key, rule.maxRequests(), rule.windowSeconds(), Instant.now())) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write(
                    String.format(
                            "{\"timestamp\":\"%s\",\"status\":429,\"error\":\"Too Many Requests\",\"message\":\"Too many requests. Please wait a few minutes and try again.\"}",
                            LocalDateTime.now()
                    )
            );
            return;
        }

        filterChain.doFilter(request, response);
    }

    public boolean allowRequest(String key, int maxRequests, long windowSeconds, Instant now) {
        if (requestWindows.size() > 5000) {
            Instant staleCutoff = now.minusSeconds(1800);
            requestWindows.entrySet().removeIf(e -> e.getValue().isEmpty() || e.getValue().peekLast().isBefore(staleCutoff));
        }

        Deque<Instant> timestamps = requestWindows.computeIfAbsent(key, k -> new ArrayDeque<>());
        Instant cutoff = now.minusSeconds(windowSeconds);

        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxRequests) {
                return false;
            }
            timestamps.addLast(now);
            return true;
        }
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }
}
