package com.snidel.store.admin.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * F12b — Merchandising Copilot v2: Dead-Stock Radar & Return Root-Cause Clustering.
 */
@RestController
@RequestMapping("/api/v1/admin/insights/v2")
@PreAuthorize("hasAnyRole('ADMIN', 'MERCHANDISER')")
@RequiredArgsConstructor
public class AdminMerchandisingV2Controller {

    private final JdbcClient jdbcClient;

    @GetMapping
    public Map<String, Object> getInsightsV2() {
        List<DeadStockAlert> deadStock = jdbcClient.sql("""
                SELECT v.id AS variant_id, p.name AS product_name, p.slug, v.sku,
                       v.color_name, v.size, v.stock,
                       COALESCE((SELECT SUM(oi.quantity) FROM order_items oi
                                 JOIN orders o ON o.id = oi.order_id
                                 WHERE oi.variant_id = v.id
                                   AND o.created_at >= DATE_SUB(NOW(), INTERVAL 30 DAY)
                                   AND o.status NOT IN ('CANCELLED', 'REJECTED')), 0) AS sold_30d,
                       COALESCE((SELECT COUNT(*) FROM wishlist_items w WHERE w.product_id = p.id), 0) AS wishlist_count
                FROM product_variants v
                JOIN products p ON p.id = v.product_id AND p.deleted_at IS NULL AND p.status = 'ACTIVE'
                WHERE v.status = 'ACTIVE' AND v.stock >= 5
                HAVING sold_30d <= 1 AND wishlist_count <= 2
                ORDER BY v.stock DESC, v.id ASC
                LIMIT 20
                """)
                .query((rs, row) -> new DeadStockAlert(
                        rs.getLong("variant_id"), rs.getString("product_name"), rs.getString("slug"),
                        rs.getString("sku"), rs.getString("color_name"), rs.getString("size"),
                        rs.getInt("stock"), rs.getInt("sold_30d"), rs.getInt("wishlist_count"),
                        rs.getInt("stock") >= 10 ? "DISCOUNT_10_15" : "BUNDLE_LOOK"
                )).list();

        List<ReturnRootCause> rootCauses = jdbcClient.sql("""
                SELECT r.product_name, r.requested_type, COUNT(*) AS return_count
                FROM return_requests r
                WHERE r.created_at >= DATE_SUB(NOW(), INTERVAL 90 DAY)
                GROUP BY r.product_name, r.requested_type
                HAVING return_count >= 1
                ORDER BY return_count DESC
                LIMIT 20
                """)
                .query((rs, row) -> new ReturnRootCause(
                        rs.getString("product_name"),
                        rs.getString("requested_type"),
                        rs.getInt("return_count"),
                        rs.getInt("return_count") >= 2
                )).list();

        return Map.of("deadStockAlerts", deadStock, "returnRootCauses", rootCauses);
    }

    public record DeadStockAlert(Long variantId, String productName, String slug, String sku,
                                 String colorName, String size, int stock, int sold30d,
                                 int wishlistCount, String suggestedAction) {}
    public record ReturnRootCause(String productName, String requestedType, int returnCount, boolean highRisk) {}
}
