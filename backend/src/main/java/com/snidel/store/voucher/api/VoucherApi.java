package com.snidel.store.voucher.api;

import java.math.BigDecimal;
import java.util.List;

public interface VoucherApi {

    /**
     * Active vouchers within their validity window that still have remaining usage,
     * ordered as exposed to the admin/storefront listings.
     */
    List<VoucherSummary> listActiveVouchers();

    /**
     * Validates a voucher against the order subtotal/shipping fee, atomically consumes one usage,
     * and returns the server-computed discount. Throws AppException (400/409) when invalid.
     * Anti-abuse (per-user limit, first-order-only) is not checked here; use the overload below.
     */
    AppliedVoucher applyAndConsumeForOrder(String code, BigDecimal subtotal, BigDecimal shippingFee);

    /**
     * Same as {@link #applyAndConsumeForOrder} plus anti-abuse checks against the buyer
     * (registered user id, or normalized guest email when {@code userId} is null).
     */
    AppliedVoucher applyAndConsumeForOrder(
            String code, BigDecimal subtotal, BigDecimal shippingFee, Long userId, String guestEmail);

    /**
     * Persists the redemption ledger row (voucher_usages) after the order is saved.
     * Idempotent per (voucher, order): a duplicate pair is ignored.
     */
    default void recordVoucherUsage(String voucherCode, Long orderId, Long userId, String guestEmail) {
        recordVoucherUsage(voucherCode, orderId, userId, guestEmail, BigDecimal.ZERO);
    }

    /**
     * Persists the redemption ledger row including the exact discount consumed from campaign budget.
     */
    default void recordVoucherUsage(
            String voucherCode, Long orderId, Long userId, String guestEmail, BigDecimal discountAmount) {
        // no-op default so callers without ledger support stay functional
    }

    /**
     * Idempotently releases a voucher usage and its campaign budget when an order is cancelled/expired.
     */
    default void releaseVoucherUsage(String voucherCode, Long orderId) {
        // no-op default so callers without rollback support stay functional
    }
}
