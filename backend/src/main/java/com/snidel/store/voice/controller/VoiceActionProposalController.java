package com.snidel.store.voice.controller;

import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.voucher.api.VoucherApi;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * F11 — AI Stylist v3 confirmed tool-calling helper (proposes safe, DB-verified 1-tap actions;
 * NEVER mutates DB without explicit user confirmation on the action card).
 */
@RestController
@RequestMapping("/api/v1/voice/actions")
@RequiredArgsConstructor
public class VoiceActionProposalController {

    private final VoucherApi voucherApi;
    private final JdbcClient jdbcClient;

    @PostMapping("/best-voucher")
    public Map<String, Object> proposeBestVoucher(@RequestBody Map<String, Object> body) {
        BigDecimal subtotal = parseBigDecimal(body.get("cartSubtotal"));
        if (subtotal.compareTo(BigDecimal.ZERO) <= 0) {
            return Map.of("available", false, "reason", "EMPTY_CART");
        }
        var active = voucherApi.listActiveVouchers();
        if (active == null || active.isEmpty()) {
            return Map.of("available", false, "reason", "NO_ACTIVE_VOUCHER");
        }
        var best = active.stream()
                .filter(v -> v.minOrderAmount() == null || subtotal.compareTo(v.minOrderAmount()) >= 0)
                .findFirst();
        if (best.isEmpty()) {
            return Map.of("available", false, "reason", "MIN_ORDER_NOT_MET");
        }
        var v = best.get();
        return Map.of(
                "available", true,
                "actionType", "APPLY_BEST_VOUCHER",
                "voucherCode", v.code(),
                "title", v.title(),
                "discountType", v.discountType().name(),
                "discountValue", v.discountValue()
        );
    }

    @PostMapping("/validate-fit-check")
    public Map<String, Object> validateFitCheckProposal(@RequestBody Map<String, Object> body) {
        Object raw = body.get("slugs");
        if (!(raw instanceof List<?> list) || list.size() < 2 || list.size() > 4) {
            throw new BadRequestException("INVALID_SLUGS", "Cần từ 2 đến 4 sản phẩm để tạo phòng Fit-Check.", "slugs");
        }
        List<String> slugs = list.stream().map(String::valueOf).map(String::trim).distinct().toList();
        List<String> valid = jdbcClient.sql("""
                SELECT slug FROM products WHERE slug IN (:slugs) AND status = 'ACTIVE' AND deleted_at IS NULL
                """).param("slugs", slugs).query(String.class).list();
        return Map.of(
                "available", valid.size() >= 2,
                "actionType", "CREATE_FIT_CHECK",
                "validSlugs", valid
        );
    }

    private static BigDecimal parseBigDecimal(Object raw) {
        if (raw == null) return BigDecimal.ZERO;
        try {
            return new BigDecimal(String.valueOf(raw).trim());
        } catch (Exception ex) {
            return BigDecimal.ZERO;
        }
    }
}
