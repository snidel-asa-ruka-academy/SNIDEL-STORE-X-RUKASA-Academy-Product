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
     */
    AppliedVoucher applyAndConsumeForOrder(String code, BigDecimal subtotal, BigDecimal shippingFee);
}
