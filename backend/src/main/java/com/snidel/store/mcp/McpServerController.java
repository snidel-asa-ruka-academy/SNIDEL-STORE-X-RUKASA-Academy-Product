package com.snidel.store.mcp;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Read-only Model Context Protocol (MCP) JSON-RPC 2.0 endpoint (2024-11-05)
 * inspired by Spree & Medusa agentic commerce servers.
 * Public callers can only access {@code search_catalog_stock}; back-office tools enforce JWT RBAC.
 */
@RestController
@RequestMapping("/api/v1/mcp")
@RequiredArgsConstructor
public class McpServerController {

    private static final String PROTOCOL_VERSION = "2024-11-05";

    private final JdbcClient jdbcClient;
    private final Clock clock;

    @PostMapping
    public Map<String, Object> handle(@RequestBody Map<String, Object> rpc) {
        Object id = rpc == null ? null : rpc.get("id");
        String method = rpc == null ? "" : String.valueOf(rpc.getOrDefault("method", ""));

        return switch (method) {
            case "initialize" -> ok(id, Map.of(
                    "protocolVersion", PROTOCOL_VERSION,
                    "capabilities", Map.of("tools", Map.of("listChanged", false)),
                    "serverInfo", Map.of("name", "snidel-store-mcp", "version", "1.0.0")
            ));
            case "tools/list" -> ok(id, Map.of("tools", listToolsForCaller()));
            case "tools/call" -> handleToolCall(id, rpc);
            default -> error(id, -32601, "Method not found: " + method);
        };
    }

    private List<Map<String, Object>> listToolsForCaller() {
        Set<String> roles = currentRoles();
        boolean isAdmin = roles.contains("ROLE_ADMIN");
        boolean isSupport = isAdmin || roles.contains("ROLE_CSKH");
        boolean isMerch = isAdmin || roles.contains("ROLE_MERCHANDISER");

        List<Map<String, Object>> tools = new ArrayList<>();
        tools.add(toolDef(
                "search_catalog_stock",
                "Tìm sản phẩm SNIDEL theo từ khóa, mức giá tối đa và kiểm tra tồn kho thật.",
                Map.of(
                        "query", Map.of("type", "string", "description", "Từ khóa tên hoặc mô tả sản phẩm"),
                        "maxPrice", Map.of("type", "number", "description", "Giá tối đa (VND)"),
                        "inStockOnly", Map.of("type", "boolean", "description", "Chỉ trả sản phẩm còn hàng"),
                        "limit", Map.of("type", "integer", "description", "Số kết quả tối đa (1-20)")
                )
        ));
        if (isSupport) {
            tools.add(toolDef(
                    "get_order_anomalies",
                    "Liệt kê đơn bất thường: PENDING quá 24h, PREORDER đang đặt cọc, hoặc DELIVERY_FAILED.",
                    Map.of("limit", Map.of("type", "integer", "description", "Số lượng tối đa (1-30)"))
            ));
            tools.add(toolDef(
                    "summarize_cancellation_reasons",
                    "Tổng hợp lý do hủy đơn gần đây trong N ngày.",
                    Map.of("days", Map.of("type", "integer", "description", "Số ngày gần nhất (1-90)"))
            ));
        }
        if (isMerch) {
            tools.add(toolDef(
                    "get_voucher_budget_health",
                    "Xem tình trạng sử dụng lượt và ngân sách chiến dịch của các mã giảm giá đang hoạt động.",
                    Map.of()
            ));
        }
        return tools;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> handleToolCall(Object id, Map<String, Object> rpc) {
        Object paramsObj = rpc.get("params");
        if (!(paramsObj instanceof Map<?, ?> rawParams)) {
            return error(id, -32602, "Invalid params");
        }
        Map<String, Object> params = (Map<String, Object>) rawParams;
        String name = String.valueOf(params.getOrDefault("name", ""));
        Map<String, Object> args = params.get("arguments") instanceof Map<?, ?> rawArgs
                ? (Map<String, Object>) rawArgs
                : Map.of();

        Set<String> roles = currentRoles();
        boolean isAdmin = roles.contains("ROLE_ADMIN");
        boolean isSupport = isAdmin || roles.contains("ROLE_CSKH");
        boolean isMerch = isAdmin || roles.contains("ROLE_MERCHANDISER");

        try {
            Object data = switch (name) {
                case "search_catalog_stock" -> searchCatalogStock(args);
                case "get_order_anomalies" -> {
                    if (!isSupport) {
                        yield null;
                    }
                    yield getOrderAnomalies(args);
                }
                case "summarize_cancellation_reasons" -> {
                    if (!isSupport) {
                        yield null;
                    }
                    yield summarizeCancellationReasons(args);
                }
                case "get_voucher_budget_health" -> {
                    if (!isMerch) {
                        yield null;
                    }
                    yield getVoucherBudgetHealth();
                }
                default -> {
                    yield "__UNKNOWN__";
                }
            };
            if ("__UNKNOWN__".equals(data)) {
                return error(id, -32602, "Unknown tool: " + name);
            }
            if (data == null) {
                return error(id, -32001, "Forbidden: insufficient role for tool " + name);
            }
            return ok(id, Map.of(
                    "content", List.of(Map.of("type", "json", "data", data)),
                    "isError", false
            ));
        } catch (RuntimeException ex) {
            return error(id, -32000, "Tool execution error: " + ex.getMessage());
        }
    }

    private List<Map<String, Object>> searchCatalogStock(Map<String, Object> args) {
        String query = args.get("query") == null ? "" : String.valueOf(args.get("query")).trim();
        BigDecimal maxPrice = toBigDecimal(args.get("maxPrice"));
        boolean inStockOnly = Boolean.TRUE.equals(args.get("inStockOnly"));
        int limit = clampInt(args.get("limit"), 10, 1, 20);

        StringBuilder sql = new StringBuilder("""
                SELECT p.slug, p.name, p.base_price, p.edition_code,
                       COALESCE(SUM(CASE WHEN pv.status = 'ACTIVE' THEN pv.stock ELSE 0 END), 0) AS total_stock
                FROM products p
                LEFT JOIN product_variants pv ON pv.product_id = p.id
                WHERE p.status = 'ACTIVE'
                """);
        Map<String, Object> params = new LinkedHashMap<>();
        if (!query.isEmpty()) {
            sql.append(" AND (LOWER(p.name) LIKE :q OR LOWER(COALESCE(p.description, '')) LIKE :q)");
            params.put("q", "%" + query.toLowerCase() + "%");
        }
        if (maxPrice != null && maxPrice.compareTo(BigDecimal.ZERO) > 0) {
            sql.append(" AND p.base_price <= :maxPrice");
            params.put("maxPrice", maxPrice);
        }
        sql.append(" GROUP BY p.id, p.slug, p.name, p.base_price, p.edition_code");
        if (inStockOnly) {
            sql.append(" HAVING total_stock > 0");
        }
        sql.append(" ORDER BY total_stock DESC, p.id DESC LIMIT :limit");
        params.put("limit", limit);

        var spec = jdbcClient.sql(sql.toString());
        for (Map.Entry<String, Object> e : params.entrySet()) {
            spec = spec.param(e.getKey(), e.getValue());
        }
        return spec.query((rs, row) -> Map.<String, Object>of(
                "slug", rs.getString("slug"),
                "name", rs.getString("name"),
                "basePrice", rs.getBigDecimal("base_price"),
                "editionCode", rs.getString("edition_code") == null ? "" : rs.getString("edition_code"),
                "totalStock", rs.getLong("total_stock")
        )).list();
    }

    private List<Map<String, Object>> getOrderAnomalies(Map<String, Object> args) {
        int limit = clampInt(args.get("limit"), 15, 1, 30);
        Instant staleBefore = Instant.now(clock).minus(24, ChronoUnit.HOURS);
        return jdbcClient.sql("""
                SELECT order_code, status, payment_status, order_type, total_amount, created_at
                FROM orders
                WHERE (status = 'PENDING' AND created_at < :staleBefore)
                   OR payment_status = 'PARTIALLY_PAID'
                   OR status = 'DELIVERY_FAILED'
                ORDER BY created_at ASC
                LIMIT :limit
                """)
                .param("staleBefore", staleBefore)
                .param("limit", limit)
                .query((rs, row) -> Map.<String, Object>of(
                        "orderCode", rs.getString("order_code"),
                        "status", rs.getString("status"),
                        "paymentStatus", rs.getString("payment_status"),
                        "orderType", rs.getString("order_type") == null ? "STANDARD" : rs.getString("order_type"),
                        "totalAmount", rs.getBigDecimal("total_amount"),
                        "createdAt", rs.getTimestamp("created_at").toInstant().toString()
                )).list();
    }

    private List<Map<String, Object>> summarizeCancellationReasons(Map<String, Object> args) {
        int days = clampInt(args.get("days"), 7, 1, 90);
        Instant since = Instant.now(clock).minus(days, ChronoUnit.DAYS);
        return jdbcClient.sql("""
                SELECT COALESCE(NULLIF(TRIM(cancel_reason), ''), 'Không ghi lý do') AS reason,
                       COUNT(*) AS cnt
                FROM orders
                WHERE status IN ('CANCELLED', 'REJECTED') AND updated_at >= :since
                GROUP BY reason
                ORDER BY cnt DESC
                LIMIT 10
                """)
                .param("since", since)
                .query((rs, row) -> Map.<String, Object>of(
                        "reason", rs.getString("reason"),
                        "count", rs.getLong("cnt")
                )).list();
    }

    private List<Map<String, Object>> getVoucherBudgetHealth() {
        return jdbcClient.sql("""
                SELECT code, title, usage_limit, used_count, max_budget, used_budget, active
                FROM vouchers
                WHERE active = 1
                ORDER BY used_budget DESC, used_count DESC
                LIMIT 25
                """)
                .query((rs, row) -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("code", rs.getString("code"));
                    item.put("title", rs.getString("title"));
                    item.put("usageLimit", rs.getObject("usage_limit", Integer.class));
                    item.put("usedCount", rs.getInt("used_count"));
                    item.put("maxBudget", rs.getBigDecimal("max_budget"));
                    item.put("usedBudget", rs.getBigDecimal("used_budget"));
                    return item;
                }).list();
    }

    private static Set<String> currentRoles() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return Set.of();
        }
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
    }

    private static Map<String, Object> toolDef(String name, String description, Map<String, Object> props) {
        return Map.of(
                "name", name,
                "description", description,
                "inputSchema", Map.of("type", "object", "properties", props)
        );
    }

    private static Map<String, Object> ok(Object id, Object result) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("jsonrpc", "2.0");
        resp.put("id", id);
        resp.put("result", result);
        return resp;
    }

    private static Map<String, Object> error(Object id, int code, String message) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("jsonrpc", "2.0");
        resp.put("id", id);
        resp.put("error", Map.of("code", code, "message", message));
        return resp;
    }

    private static BigDecimal toBigDecimal(Object val) {
        if (val == null) return null;
        if (val instanceof BigDecimal bd) return bd;
        if (val instanceof Number n) return BigDecimal.valueOf(n.doubleValue());
        try {
            return new BigDecimal(String.valueOf(val).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static int clampInt(Object val, int fallback, int min, int max) {
        if (val instanceof Number n) {
            return Math.max(min, Math.min(max, n.intValue()));
        }
        if (val != null) {
            try {
                return Math.max(min, Math.min(max, Integer.parseInt(String.valueOf(val).trim())));
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }
}
