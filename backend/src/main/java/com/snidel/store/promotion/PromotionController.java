package com.snidel.store.promotion;

import com.snidel.store.audit.service.AuditLogService;
import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.api.VariantSnapshot;
import com.snidel.store.shared.cache.BoundedTtlCache;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * F03 — Shop-the-Look Bundle & Gift-with-Purchase (GWP) API.
 */
@RestController
@RequiredArgsConstructor
public class PromotionController {

    private final JdbcClient jdbcClient;
    private final CatalogApi catalogApi;
    private final ObjectProvider<AuditLogService> auditLogProvider;
    private final Clock clock;
    private final BoundedTtlCache<List<PromotionRuleView>> activeRulesCache = new BoundedTtlCache<>(4, 60_000L);

    @GetMapping("/api/v1/promotions/active")
    public List<PromotionRuleView> listActive() {
        return activeRulesCache.getOrLoad("active", () -> loadRules(true, Instant.now(clock)));
    }

    @PostMapping("/api/v1/promotions/evaluate")
    public EvaluatePromotionsResponse evaluate(@RequestBody EvaluatePromotionsRequest request) {
        if (request == null || request.items() == null || request.items().isEmpty()) {
            return new EvaluatePromotionsResponse(List.of(), List.of(), BigDecimal.ZERO, null, List.of());
        }
        List<Long> variantIds = request.items().stream().map(ItemQty::variantId).toList();
        Map<Long, VariantSnapshot> snapshots = catalogApi.findVariantSnapshots(variantIds);
        BigDecimal subtotal = BigDecimal.ZERO;
        Set<Long> distinctProductIds = new HashSet<>();
        for (ItemQty item : request.items()) {
            if (item.quantity() <= 0) continue;
            VariantSnapshot snap = snapshots.get(item.variantId());
            if (snap == null) continue;
            subtotal = subtotal.add(snap.unitPrice().multiply(BigDecimal.valueOf(item.quantity())));
            distinctProductIds.add(snap.productId());
        }

        Instant now = Instant.now(clock);
        List<PromotionRuleView> rules = loadRules(true, now);
        List<AppliedBundle> bundles = new ArrayList<>();
        List<GwpGift> gifts = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        BigDecimal totalDiscount = BigDecimal.ZERO;
        UpcomingGwp upcoming = null;

        for (PromotionRuleView rule : rules) {
            if ("GWP".equals(rule.ruleType())) {
                if (subtotal.compareTo(rule.minOrderAmount()) >= 0 && rule.gwpVariantId() != null) {
                    VariantSnapshot giftSnap = catalogApi.findVariantSnapshot(rule.gwpVariantId()).orElse(null);
                    if (giftSnap != null && giftSnap.active() && giftSnap.stock() >= rule.gwpQuantity()) {
                        gifts.add(new GwpGift(rule.code(), rule.name(), giftSnap.variantId(), giftSnap.productName(), rule.gwpQuantity()));
                    } else {
                        warnings.add("GWP_OUT_OF_STOCK:" + rule.code());
                    }
                } else if (upcoming == null) {
                    BigDecimal remain = rule.minOrderAmount().subtract(subtotal).max(BigDecimal.ZERO);
                    upcoming = new UpcomingGwp(rule.name(), rule.minOrderAmount(), remain);
                }
            } else {
                if (distinctProductIds.size() >= rule.minItems() && subtotal.compareTo(rule.minOrderAmount()) >= 0) {
                    BigDecimal disc = BigDecimal.ZERO;
                    if ("BUNDLE_PERCENT".equals(rule.ruleType()) && rule.discountPercent() != null) {
                        disc = subtotal.multiply(BigDecimal.valueOf(rule.discountPercent()))
                                .divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN);
                    } else if ("BUNDLE_FIXED".equals(rule.ruleType()) && rule.discountAmount() != null) {
                        disc = rule.discountAmount();
                    }
                    if (rule.maxDiscount() != null && disc.compareTo(rule.maxDiscount()) > 0) {
                        disc = rule.maxDiscount();
                    }
                    disc = disc.min(subtotal);
                    if (disc.compareTo(BigDecimal.ZERO) > 0) {
                        bundles.add(new AppliedBundle(rule.code(), rule.name(), disc));
                        totalDiscount = totalDiscount.add(disc);
                        break; // Apply highest-priority bundle rule.
                    }
                }
            }
        }
        return new EvaluatePromotionsResponse(bundles, gifts, totalDiscount, upcoming, warnings);
    }

    @GetMapping("/api/v1/admin/promotions")
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANDISER')")
    public List<PromotionRuleView> listAdmin() {
        return loadRules(false, Instant.now(clock));
    }

    @PostMapping("/api/v1/admin/promotions")
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANDISER')")
    @Transactional
    public PromotionRuleView create(@AuthenticationPrincipal Jwt jwt, @RequestBody UpsertPromotionRequest req) {
        if (req == null || req.code() == null || req.code().isBlank() || req.name() == null || req.name().isBlank()) {
            throw new BadRequestException("INVALID_PROMOTION", "Mã và tên khuyến mãi không được để trống.", "code");
        }
        jdbcClient.sql("""
                INSERT INTO promotion_rules (code, name, description, rule_type, priority, stackable_with_voucher,
                    min_order_amount, min_items, discount_percent, discount_amount, max_discount, gwp_variant_id, gwp_quantity, active)
                VALUES (:code, :name, :desc, :type, :prio, :stack, :minAmt, :minItems, :pct, :amt, :maxD, :gwpV, :gwpQ, :active)
                """)
                .param("code", req.code().trim().toUpperCase())
                .param("name", req.name().trim())
                .param("desc", req.description())
                .param("type", req.ruleType() != null ? req.ruleType() : "BUNDLE_PERCENT")
                .param("prio", req.priority() != null ? req.priority() : 0)
                .param("stack", Boolean.TRUE.equals(req.stackableWithVoucher()))
                .param("minAmt", req.minOrderAmount() != null ? req.minOrderAmount() : BigDecimal.ZERO)
                .param("minItems", req.minItems() != null ? req.minItems() : 2)
                .param("pct", req.discountPercent())
                .param("amt", req.discountAmount())
                .param("maxD", req.maxDiscount())
                .param("gwpV", req.gwpVariantId())
                .param("gwpQ", req.gwpQuantity() != null ? req.gwpQuantity() : 1)
                .param("active", req.active() == null || req.active())
                .update();
        AuditLogService audit = auditLogProvider.getIfAvailable();
        if (audit != null && jwt != null) {
            audit.record(jwt.getSubject(), "PROMOTION_UPSERT", "PROMOTION", req.code().trim().toUpperCase(),
                    null, Map.of("name", req.name(), "ruleType", String.valueOf(req.ruleType())));
        }
        activeRulesCache.evictAll();
        return loadRules(false, Instant.now(clock)).stream()
                .filter(r -> r.code().equalsIgnoreCase(req.code().trim()))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("PROMOTION_NOT_FOUND", "Không tìm thấy chương trình."));
    }

    @PatchMapping("/api/v1/admin/promotions/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANDISER')")
    @Transactional
    public Map<String, Object> toggleStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id, @RequestBody Map<String, Boolean> body) {
        boolean active = Boolean.TRUE.equals(body.get("active"));
        int updated = jdbcClient.sql("UPDATE promotion_rules SET active = :active WHERE id = :id")
                .param("active", active).param("id", id).update();
        if (updated == 0) {
            throw new NotFoundException("PROMOTION_NOT_FOUND", "Không tìm thấy chương trình khuyến mãi.");
        }
        AuditLogService audit = auditLogProvider.getIfAvailable();
        if (audit != null && jwt != null) {
            audit.record(jwt.getSubject(), "PROMOTION_STATUS_CHANGE", "PROMOTION", String.valueOf(id), null, Map.of("active", active));
        }
        activeRulesCache.evictAll();
        return Map.of("id", id, "active", active);
    }

    private List<PromotionRuleView> loadRules(boolean onlyActive, Instant now) {
        String sql = onlyActive
                ? """
                    SELECT id, code, name, description, rule_type, priority, stackable_with_voucher,
                           min_order_amount, min_items, discount_percent, discount_amount, max_discount,
                           gwp_variant_id, gwp_quantity, active
                    FROM promotion_rules
                    WHERE active = 1
                      AND (starts_at IS NULL OR starts_at <= :now)
                      AND (expires_at IS NULL OR expires_at >= :now)
                    ORDER BY priority DESC, id DESC
                  """
                : """
                    SELECT id, code, name, description, rule_type, priority, stackable_with_voucher,
                           min_order_amount, min_items, discount_percent, discount_amount, max_discount,
                           gwp_variant_id, gwp_quantity, active
                    FROM promotion_rules
                    ORDER BY priority DESC, id DESC
                  """;
        var spec = jdbcClient.sql(sql);
        if (onlyActive) spec = spec.param("now", now);
        return spec.query((rs, row) -> new PromotionRuleView(
                rs.getLong("id"), rs.getString("code"), rs.getString("name"), rs.getString("description"),
                rs.getString("rule_type"), rs.getInt("priority"), rs.getBoolean("stackable_with_voucher"),
                rs.getBigDecimal("min_order_amount"), rs.getInt("min_items"),
                rs.getObject("discount_percent", Integer.class), rs.getBigDecimal("discount_amount"),
                rs.getBigDecimal("max_discount"), rs.getObject("gwp_variant_id", Long.class),
                rs.getInt("gwp_quantity"), rs.getBoolean("active")
        )).list();
    }

    public record ItemQty(Long variantId, int quantity) {}
    public record EvaluatePromotionsRequest(List<ItemQty> items, String voucherCode) {}
    public record AppliedBundle(String code, String name, BigDecimal discountAmount) {}
    public record GwpGift(String ruleCode, String ruleName, Long variantId, String productName, int quantity) {}
    public record UpcomingGwp(String ruleName, BigDecimal minOrderAmount, BigDecimal remainingAmount) {}
    public record EvaluatePromotionsResponse(List<AppliedBundle> appliedBundles, List<GwpGift> gwpGifts,
                                             BigDecimal totalBundleDiscount, UpcomingGwp upcomingGwp, List<String> warnings) {}
    public record PromotionRuleView(Long id, String code, String name, String description, String ruleType,
                                    int priority, boolean stackableWithVoucher, BigDecimal minOrderAmount,
                                    int minItems, Integer discountPercent, BigDecimal discountAmount,
                                    BigDecimal maxDiscount, Long gwpVariantId, int gwpQuantity, boolean active) {}
    public record UpsertPromotionRequest(String code, String name, String description, String ruleType,
                                         Integer priority, Boolean stackableWithVoucher, BigDecimal minOrderAmount,
                                         Integer minItems, Integer discountPercent, BigDecimal discountAmount,
                                         BigDecimal maxDiscount, Long gwpVariantId, Integer gwpQuantity, Boolean active) {}
}
