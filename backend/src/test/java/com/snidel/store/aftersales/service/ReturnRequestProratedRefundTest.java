package com.snidel.store.aftersales.service;

import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.OrderItem;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class ReturnRequestProratedRefundTest {

    private static Order order(BigDecimal subtotal, BigDecimal discountAmount,
                               BigDecimal storeCreditUsed, BigDecimal totalAmount) {
        Order order = Order.builder()
                .orderCode("ORD-PRORATE-001")
                .subtotal(subtotal)
                .discountAmount(discountAmount)
                .totalAmount(totalAmount)
                .shippingFee(BigDecimal.ZERO)
                .recipientName("Test")
                .recipientPhone("0900000000")
                .shippingAddressSnapshot("HCM")
                .build();
        order.setStoreCreditUsed(storeCreditUsed);
        return order;
    }

    private static OrderItem item(BigDecimal lineTotal) {
        return OrderItem.builder()
                .productNameSnapshot("Dress")
                .skuSnapshot("SKU-1")
                .colorSnapshot("White")
                .sizeSnapshot("M")
                .unitPrice(lineTotal)
                .quantity(1)
                .lineTotal(lineTotal)
                .build();
    }

    @Test
    void partialReturnProratesVoucherDiscountProportionally() {
        // 2 items of 200,000 each -> subtotal 400,000; voucher 200,000 -> total 200,000
        Order order = order(
                new BigDecimal("400000"),
                new BigDecimal("200000"),
                BigDecimal.ZERO,
                new BigDecimal("200000")
        );
        OrderItem returnedItem = item(new BigDecimal("200000"));

        BigDecimal refund = ReturnRequestService.calculateProratedRefundAmount(order, returnedItem);

        // Half the voucher discount (100,000) is attributed to this item.
        assertThat(refund).isEqualByComparingTo(new BigDecimal("100000"));
    }

    @Test
    void storeCreditUsedIsNotSubtractedFromRefund() {
        // subtotal 400,000; discountAmount 300,000 (200,000 voucher + 100,000 store credit)
        // storeCreditUsed 100,000; totalAmount 100,000
        Order order = order(
                new BigDecimal("400000"),
                new BigDecimal("300000"),
                new BigDecimal("100000"),
                new BigDecimal("100000")
        );
        OrderItem returnedItem = item(new BigDecimal("200000"));

        BigDecimal refund = ReturnRequestService.calculateProratedRefundAmount(order, returnedItem);

        // Voucher portion = discountAmount - storeCreditUsed = 200,000.
        // Prorated for one of two equal items = 100,000 -> net = 200,000 - 100,000 = 100,000.
        // Customer's 100,000 Store Credit is NOT subtracted.
        assertThat(refund).isEqualByComparingTo(new BigDecimal("100000"));
    }

    @Test
    void orderWithoutVoucherReturnsFullLineTotal() {
        Order order = order(
                new BigDecimal("400000"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                new BigDecimal("400000")
        );
        OrderItem returnedItem = item(new BigDecimal("200000"));

        BigDecimal refund = ReturnRequestService.calculateProratedRefundAmount(order, returnedItem);

        assertThat(refund).isEqualByComparingTo(new BigDecimal("200000"));
    }
}
