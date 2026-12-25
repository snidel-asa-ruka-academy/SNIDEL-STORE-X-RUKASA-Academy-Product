package com.snidel.store.mcp;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class McpServerControllerTest {

    private McpServerController controller;

    @BeforeEach
    void setUp() {
        JdbcClient jdbcClient = Mockito.mock(JdbcClient.class);
        Clock clock = Clock.fixed(Instant.parse("2026-12-21T00:00:00Z"), ZoneOffset.UTC);
        controller = new McpServerController(jdbcClient, clock);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void initializeReturnsProtocolVersion2024_11_05() {
        Map<String, Object> response = controller.handle(Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "initialize"
        ));

        assertThat(response.get("jsonrpc")).isEqualTo("2.0");
        assertThat(response.get("id")).isEqualTo(1);
        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) response.get("result");
        assertThat(result.get("protocolVersion")).isEqualTo("2024-11-05");
        assertThat(response).doesNotContainKey("error");
    }

    @Test
    @SuppressWarnings("unchecked")
    void anonymousToolsListExposesOnlySearchCatalogStock() {
        Map<String, Object> response = controller.handle(Map.of(
                "jsonrpc", "2.0",
                "id", 2,
                "method", "tools/list"
        ));

        Map<String, Object> result = (Map<String, Object>) response.get("result");
        List<Map<String, Object>> tools = (List<Map<String, Object>>) result.get("tools");

        assertThat(tools).extracting(t -> t.get("name"))
                .containsExactly("search_catalog_stock");
    }

    @Test
    @SuppressWarnings("unchecked")
    void anonymousToolCallToGetOrderAnomaliesReturnsForbiddenError() {
        Map<String, Object> response = controller.handle(Map.of(
                "jsonrpc", "2.0",
                "id", 3,
                "method", "tools/call",
                "params", Map.of(
                        "name", "get_order_anomalies",
                        "arguments", Map.of("limit", 5)
                )
        ));

        assertThat(response).doesNotContainKey("result");
        Map<String, Object> error = (Map<String, Object>) response.get("error");
        assertThat(error.get("code")).isEqualTo(-32001);
    }

    @Test
    @SuppressWarnings("unchecked")
    void unknownMethodReturnsMethodNotFoundError() {
        Map<String, Object> response = controller.handle(Map.of(
                "jsonrpc", "2.0",
                "id", 4,
                "method", "does/not/exist"
        ));

        Map<String, Object> error = (Map<String, Object>) response.get("error");
        assertThat(error.get("code")).isEqualTo(-32601);
    }
}
