package com.snidel.store.observability;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ApiMetricsServiceTest {

    @Test
    void computesLatencyPercentilesPerRouteGroup() {
        ApiMetricsService service = new ApiMetricsService();

        // 100 samples with durations 1..100ms -> p50=50, p95=95, p99=99
        for (int i = 1; i <= 100; i++) {
            service.record("catalog", 200, i);
        }

        Map<String, Object> snapshot = service.snapshot();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> routes = (List<Map<String, Object>>) snapshot.get("routes");
        Map<String, Object> catalog = routes.stream()
                .filter(r -> "catalog".equals(r.get("group")))
                .findFirst()
                .orElseThrow();

        assertThat(catalog.get("p50Ms")).isEqualTo(50L);
        assertThat(catalog.get("p95Ms")).isEqualTo(95L);
        assertThat(catalog.get("p99Ms")).isEqualTo(99L);
        assertThat(catalog.get("requests")).isEqualTo(100L);
    }

    @Test
    void errorRateCountsServerErrorsOnly() {
        ApiMetricsService service = new ApiMetricsService();

        // 4 requests: 1 server error (500), 1 client error (404), 2 OK -> server error rate = 25.0%
        service.record("orders", 200, 10);
        service.record("orders", 200, 20);
        service.record("orders", 404, 15);
        service.record("orders", 500, 30);

        Map<String, Object> snapshot = service.snapshot();

        assertThat(snapshot.get("totalRequests")).isEqualTo(4L);
        assertThat(snapshot.get("totalServerErrors")).isEqualTo(1L);
        assertThat(snapshot.get("errorRatePct")).isEqualTo(25.0);
    }

    @Test
    void checkoutErrorRateCountsBothClientAndServerErrors() {
        ApiMetricsService service = new ApiMetricsService();

        // checkout: 5 requests, 1x 500 + 1x 400 = 2 errors -> 40.0%
        service.record("checkout", 200, 100);
        service.record("checkout", 200, 110);
        service.record("checkout", 200, 120);
        service.record("checkout", 400, 90);
        service.record("checkout", 500, 200);
        // unrelated group errors must not leak into checkout metrics
        service.record("catalog", 500, 50);
        service.record("catalog", 200, 20);

        Map<String, Object> snapshot = service.snapshot();

        assertThat(snapshot.get("checkoutRequests")).isEqualTo(5L);
        assertThat(snapshot.get("checkoutErrorRatePct")).isEqualTo(40.0);
        // overall server error rate: 2 server errors (checkout 500 + catalog 500) out of 7 = 28.57%
        assertThat(snapshot.get("totalRequests")).isEqualTo(7L);
        assertThat(snapshot.get("totalServerErrors")).isEqualTo(2L);
        assertThat(snapshot.get("errorRatePct")).isEqualTo(28.57);
    }

    @Test
    void emptySnapshotReturnsZeroedRates() {
        ApiMetricsService service = new ApiMetricsService();

        Map<String, Object> snapshot = service.snapshot();

        assertThat(snapshot.get("totalRequests")).isEqualTo(0L);
        assertThat(snapshot.get("errorRatePct")).isEqualTo(0.0);
        assertThat(snapshot.get("checkoutErrorRatePct")).isEqualTo(0.0);
    }
}
