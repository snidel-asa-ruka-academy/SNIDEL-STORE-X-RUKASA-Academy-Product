package com.snidel.store.bopis;

import com.snidel.store.audit.service.AuditLogService;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * F05 — Click & Collect / Boutique multi-location inventory API.
 */
@RestController
@RequiredArgsConstructor
public class LocationController {

    private final JdbcClient jdbcClient;
    private final ObjectProvider<AuditLogService> auditLogProvider;

    @GetMapping("/api/v1/locations")
    public List<StoreLocationView> listLocations() {
        return jdbcClient.sql("""
                SELECT id, code, name, city, address, phone, opening_hours, pickup_enabled, active
                FROM store_locations
                WHERE active = 1
                ORDER BY id ASC
                """)
                .query((rs, row) -> new StoreLocationView(
                        rs.getLong("id"), rs.getString("code"), rs.getString("name"),
                        rs.getString("city"), rs.getString("address"), rs.getString("phone"),
                        rs.getString("opening_hours"), rs.getBoolean("pickup_enabled"), rs.getBoolean("active")
                )).list();
    }

    @GetMapping("/api/v1/products/{slug}/availability")
    public List<VariantLocationStockView> getProductAvailability(@PathVariable String slug) {
        return jdbcClient.sql("""
                SELECT v.id AS variant_id, v.color_name, v.size, l.code AS location_code,
                       l.name AS location_name, l.city, COALESCE(vls.stock, 0) AS stock, l.pickup_enabled
                FROM products p
                JOIN product_variants v ON v.product_id = p.id AND v.status = 'ACTIVE'
                CROSS JOIN store_locations l ON l.active = 1
                LEFT JOIN variant_location_stocks vls ON vls.variant_id = v.id AND vls.location_id = l.id
                WHERE p.slug = :slug AND p.deleted_at IS NULL
                ORDER BY v.id ASC, l.id ASC
                """)
                .param("slug", slug)
                .query((rs, row) -> new VariantLocationStockView(
                        rs.getLong("variant_id"), rs.getString("color_name"), rs.getString("size"),
                        rs.getString("location_code"), rs.getString("location_name"), rs.getString("city"),
                        rs.getInt("stock"), rs.getBoolean("pickup_enabled")
                )).list();
    }

    @PatchMapping("/api/v1/admin/locations/{code}/stocks")
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANDISER')")
    @Transactional
    public Map<String, Object> updateStock(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String code,
            @RequestBody UpdateLocationStockRequest request
    ) {
        if (request == null || request.variantId() == null || request.stock() == null || request.stock() < 0) {
            throw new BadRequestException("INVALID_STOCK", "variantId và stock (>= 0) là bắt buộc.", "stock");
        }
        Long locationId = jdbcClient.sql("SELECT id FROM store_locations WHERE code = :code")
                .param("code", code.trim().toUpperCase())
                .query(Long.class).optional()
                .orElseThrow(() -> new NotFoundException("LOCATION_NOT_FOUND", "Không tìm thấy điểm kho."));

        jdbcClient.sql("""
                INSERT INTO variant_location_stocks (variant_id, location_id, stock)
                VALUES (:vid, :lid, :stock)
                ON DUPLICATE KEY UPDATE stock = :stock
                """)
                .param("vid", request.variantId()).param("lid", locationId).param("stock", request.stock())
                .update();

        AuditLogService audit = auditLogProvider.getIfAvailable();
        if (audit != null && jwt != null) {
            audit.record(jwt.getSubject(), "LOCATION_STOCK_UPDATE", "LOCATION", code,
                    null, Map.of("variantId", request.variantId(), "stock", request.stock()));
        }
        return Map.of("locationCode", code, "variantId", request.variantId(), "stock", request.stock());
    }

    public record StoreLocationView(Long id, String code, String name, String city, String address,
                                    String phone, String openingHours, boolean pickupEnabled, boolean active) {}
    public record VariantLocationStockView(Long variantId, String colorName, String size, String locationCode,
                                           String locationName, String city, int stock, boolean pickupEnabled) {}
    public record UpdateLocationStockRequest(Long variantId, Integer stock) {}
}
