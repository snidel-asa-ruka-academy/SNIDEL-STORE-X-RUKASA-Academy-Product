package com.snidel.store.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
public class ApiMetricsFilter extends OncePerRequestFilter {

    private final ObjectProvider<ApiMetricsService> metricsServiceProvider;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        if (path == null || !path.startsWith("/api/")) {
            filterChain.doFilter(request, response);
            return;
        }
        long startNanos = System.nanoTime();
        try {
            filterChain.doFilter(request, response);
        } finally {
            ApiMetricsService metricsService = metricsServiceProvider.getIfAvailable();
            if (metricsService != null) {
                long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
                metricsService.record(classifyRouteGroup(request.getMethod(), path), response.getStatus(), durationMs);
            }
        }
    }

    static String classifyRouteGroup(String method, String path) {
        if (path.startsWith("/api/v1/orders") && "POST".equalsIgnoreCase(method)
                && (path.equals("/api/v1/orders") || path.equals("/api/v1/orders/guest"))) {
            return "checkout";
        }
        if (path.startsWith("/api/v1/products")) return "catalog";
        if (path.startsWith("/api/v1/vouchers")) return "vouchers";
        if (path.startsWith("/api/v1/promotions")) return "promotions";
        if (path.startsWith("/api/v1/cart")) return "cart";
        if (path.startsWith("/api/v1/orders")) return "orders";
        if (path.startsWith("/api/v1/payments") || path.startsWith("/api/v1/webhooks")) return "payments";
        if (path.startsWith("/api/v1/voice") || path.startsWith("/api/v1/try-on")) return "ai";
        if (path.startsWith("/api/v1/mcp")) return "mcp";
        if (path.startsWith("/api/v1/admin")) return "admin";
        if (path.startsWith("/api/v1/realtime")) return "realtime";
        return "other";
    }
}
