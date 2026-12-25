package com.snidel.store.observability;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lightweight bounded in-memory request latency (p50/p95/p99) and error-rate tracker.
 * Designed for Render Free 512MB RAM (< 150 KB steady memory footprint).
 */
@Service
public class ApiMetricsService {

    private static final int MAX_SAMPLES_PER_GROUP = 256;
    private static final int MAX_GROUPS = 40;

    private final Object lock = new Object();
    private final Map<String, RouteStats> statsByGroup = new LinkedHashMap<>();

    public void record(String routeGroup, int status, long durationMs) {
        String key = (routeGroup == null || routeGroup.isBlank()) ? "other" : routeGroup;
        synchronized (lock) {
            RouteStats stats = statsByGroup.get(key);
            if (stats == null) {
                if (statsByGroup.size() >= MAX_GROUPS) {
                    stats = statsByGroup.computeIfAbsent("other", k -> new RouteStats());
                } else {
                    stats = new RouteStats();
                    statsByGroup.put(key, stats);
                }
            }
            stats.record(status, Math.max(0L, durationMs));
        }
    }

    public Map<String, Object> snapshot() {
        List<Map<String, Object>> routes = new ArrayList<>();
        long totalRequests = 0L;
        long totalErrors = 0L;
        long checkoutRequests = 0L;
        long checkoutErrors = 0L;

        synchronized (lock) {
            for (Map.Entry<String, RouteStats> entry : statsByGroup.entrySet()) {
                RouteStats s = entry.getValue();
                totalRequests += s.requests;
                totalErrors += s.serverErrors;
                if ("checkout".equals(entry.getKey())) {
                    checkoutRequests += s.requests;
                    checkoutErrors += s.clientErrors + s.serverErrors;
                }
                routes.add(s.toView(entry.getKey()));
            }
        }
        routes.sort(Comparator.comparingLong((Map<String, Object> m) -> (Long) m.get("requests")).reversed());

        double errorRate = totalRequests == 0 ? 0.0 : (totalErrors * 100.0) / totalRequests;
        double checkoutErrorRate = checkoutRequests == 0 ? 0.0 : (checkoutErrors * 100.0) / checkoutRequests;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalRequests", totalRequests);
        result.put("totalServerErrors", totalErrors);
        result.put("errorRatePct", Math.round(errorRate * 100.0) / 100.0);
        result.put("checkoutRequests", checkoutRequests);
        result.put("checkoutErrorRatePct", Math.round(checkoutErrorRate * 100.0) / 100.0);
        result.put("routes", routes);
        return result;
    }

    private static final class RouteStats {
        private long requests;
        private long clientErrors;
        private long serverErrors;
        private final long[] samples = new long[MAX_SAMPLES_PER_GROUP];
        private int sampleCount;
        private int writeIdx;

        void record(int status, long durationMs) {
            requests++;
            if (status >= 500) {
                serverErrors++;
            } else if (status >= 400) {
                clientErrors++;
            }
            samples[writeIdx] = durationMs;
            writeIdx = (writeIdx + 1) % MAX_SAMPLES_PER_GROUP;
            if (sampleCount < MAX_SAMPLES_PER_GROUP) {
                sampleCount++;
            }
        }

        Map<String, Object> toView(String group) {
            long[] copy = Arrays.copyOf(samples, sampleCount);
            Arrays.sort(copy);
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("group", group);
            view.put("requests", requests);
            view.put("clientErrors", clientErrors);
            view.put("serverErrors", serverErrors);
            view.put("p50Ms", percentile(copy, 0.50));
            view.put("p95Ms", percentile(copy, 0.95));
            view.put("p99Ms", percentile(copy, 0.99));
            return view;
        }

        private static long percentile(long[] sorted, double p) {
            if (sorted.length == 0) {
                return 0L;
            }
            int idx = (int) Math.ceil(p * sorted.length) - 1;
            idx = Math.max(0, Math.min(idx, sorted.length - 1));
            return sorted[idx];
        }
    }
}
