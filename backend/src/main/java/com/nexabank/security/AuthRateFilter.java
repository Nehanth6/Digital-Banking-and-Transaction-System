package com.nexabank.security;

import com.nexabank.exception.GlobalExceptionHandler;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

final class AuthRateFilter extends OncePerRequestFilter {
    private final GlobalExceptionHandler errors;
    private final Map<String, ArrayDeque<Long>> counts = new HashMap<>();

    AuthRateFilter(GlobalExceptionHandler errors) { this.errors = errors; }

    private synchronized boolean allowed(String key, int limit) {
        long now = System.currentTimeMillis();
        if (counts.size() >= 10000) counts.values().removeIf(q -> q.getLast() <= now - 60000);
        if (counts.size() >= 10000 && !counts.containsKey(key)) return false;
        var window = counts.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        while (!window.isEmpty() && window.getFirst() <= now - 60000) window.removeFirst();
        if (window.size() >= limit) return false;
        window.addLast(now);
        return true;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String path = request.getRequestURI();
        if ("POST".equals(request.getMethod()) && path.startsWith("/api/v1/auth/")) {
            int limit = path.endsWith("/resend-verification") || path.endsWith("/forgot-password") ? 5 : 30;
            if (!allowed(request.getRemoteAddr() + ":" + path, limit)) {
                errors.write(response, GlobalExceptionHandler.problem(HttpStatus.TOO_MANY_REQUESTS,
                    "RATE_LIMIT", "Too many requests. Try again in one minute."));
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
