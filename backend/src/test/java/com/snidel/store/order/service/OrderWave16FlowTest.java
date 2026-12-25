package com.snidel.store.order.service;

import com.snidel.store.cart.api.CartApi;
import com.snidel.store.cart.api.CartCheckoutItem;
import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.api.VariantSnapshot;
import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.ProductVariant;
import com.snidel.store.identity.api.AddressSnapshot;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.inventory.service.InventoryReservationService;
import com.snidel.store.notification.channel.NotificationChannelFactory;
import com.snidel.store.notification.domain.NotificationType;
import com.snidel.store.order.domain.OrderStateMachine;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.dto.request.CancelOrderRequest;
import com.snidel.store.order.dto.request.PlaceOrderRequest;
import com.snidel.store.order.dto.request.UpdateShippingAddressRequest;
import com.snidel.store.order.dto.request.UpsertShipmentRequest;
import com.snidel.store.order.dto.response.PlaceOrderResponse;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.OrderItem;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.order.repository.OrderStatusHistoryRepository;
import com.snidel.store.order.repository.ShipmentRepository;
import com.snidel.store.payment.api.PaymentApi;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.shared.config.SePayProperties;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderWave16FlowTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final long USER_ID = 1L;

    @Mock private OrderRepository orderRepository;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private OrderStatusHistoryRepository historyRepository;
    @Mock private ShipmentRepository shipmentRepository;
    @Mock private IdentityApi identityApi;
    @Mock private CatalogApi catalogApi;
    @Mock private CartApi cartApi;
    @Mock private PaymentApi paymentApi;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private TransactionTemplate transactionTemplate;
    @Mock private InventoryReservationService inventoryReservationService;
    @Mock private NotificationChannelFactory notificationChannelFactory;

    private OrderPlacementService placementService;
    private OrderLifecycleService lifecycleService;
    private OrderFulfillmentService fulfillmentService;

    @BeforeEach
    void setUp() {
        SePayProperties props = new SePayProperties(
                "merchant", "secret", "https://pay-sandbox.sepay.vn/v1/checkout/init", 300, 15);
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        OrderSupport support = new OrderSupport(orderItemRepository, historyRepository, shipmentRepository, catalogApi);
        placementService = new OrderPlacementService(
                orderRepository,
                orderItemRepository,
                support,
                identityApi,
                catalogApi,
                cartApi,
                paymentApi,
                props,
                eventPublisher,
                transactionTemplate,
                clock,
                null,
                new ShippingFeeCalculator(),
                inventoryReservationService
        );
        lifecycleService = new OrderLifecycleService(
                orderRepository,
                shipmentRepository,
                support,
                new OrderStateMachine(),
                identityApi,
                paymentApi,
                eventPublisher,
                clock,
                notificationChannelFactory
        );
        fulfillmentService = new OrderFulfillmentService(
                orderRepository, shipmentRepository, identityApi, paymentApi, clock);
        lenient().when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            org.springframework.transaction.support.TransactionCallback<?> callback = inv.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
    }

    private void stubCustomer() {
        when(identityApi.requireActiveUser("uid-1"))
                .thenReturn(new AuthenticatedUser(USER_ID, "uid-1", "a@snidel.vn", "Anh", "CUSTOMER", false));
    }

    private void stubAddress() {
        when(identityApi.findAddressSnapshot(USER_ID, 5L))
                .thenReturn(Optional.of(new AddressSnapshot(5L, "Anh", "0909123456", "72 Le Thanh Ton, TP.HCM")));
    }

    private static VariantSnapshot preorderSnapshot(BigDecimal price, Integer percent) {
        return new VariantSnapshot(10L, 100L, "Áo tweed", "ao-tweed", "SKU-10", "Ivory", "M", null,
                price, 10, true, true, NOW.plus(10, ChronoUnit.DAYS), percent);
    }

    private static VariantSnapshot standardSnapshot(BigDecimal price) {
        return new VariantSnapshot(10L, 100L, "Áo tweed", "ao-tweed", "SKU-10", "Ivory", "M", null,
                price, 10, true);
    }

    private static ProductVariant lockedVariant(int stock) {
        ProductVariant variant = ProductVariant.builder()
                .productId(100L)
                .sku("SKU-10")
                .colorName("Ivory")
                .colorHex("#FFF8F0")
                .size("M")
                .price(new BigDecimal("1500000"))
                .stock(stock)
                .status(CatalogStatus.ACTIVE)
                .build();
        variant.setId(10L);
        return variant;
    }

    private void stubOrderPersist() {
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> {
            Order order = inv.getArgument(0);
            order.setId(99L);
            return order;
        });
        when(orderItemRepository.findByOrderIdOrderByIdAsc(99L)).thenReturn(List.of());
        when(shipmentRepository.findByOrderIdOrderByCreatedAtAscIdAsc(99L)).thenReturn(List.of());
        when(historyRepository.findByOrderIdOrderByCreatedAtAscIdAsc(99L)).thenReturn(List.of());
    }

    @Test
    void placeOrder_preorderSePay_computesDepositAndInitiatesDepositPayment() {
        stubCustomer();
        stubAddress();
        when(cartApi.getCartItemsForCheckout(USER_ID)).thenReturn(List.of(new CartCheckoutItem(10L, 10L, 1)));
        when(catalogApi.findVariantSnapshots(List.of(10L)))
                .thenReturn(Map.of(10L, preorderSnapshot(new BigDecimal("1500000"), 30)));
        ProductVariant variant = lockedVariant(10);
        when(inventoryReservationService.lockVariantsInOrder(List.of(10L))).thenReturn(Map.of(10L, variant));
        when(inventoryReservationService.computeAvailableStock(variant, "res-tok", NOW)).thenReturn(10);
        stubOrderPersist();
        when(paymentApi.initiatePayment(eq(99L), anyString(), eq(PaymentMethod.SEPAY), any()))
                .thenReturn(new PaymentSessionResponse(PaymentMethod.SEPAY, true, "https://checkout", Map.of()));

        PlaceOrderResponse response = placementService.placeOrder(
                "uid-1",
                new PlaceOrderRequest(5L, null, null, null, PaymentMethod.SEPAY, null,
                        null, null, null, "res-tok"),
                null
        );

        // subtotal 1.5M (<2M) inner-city shipping 25k -> total 1,525,000; 30% deposit = 450,000
        assertThat(response.order().orderType()).isEqualTo("PREORDER");
        assertThat(response.order().subtotal()).isEqualByComparingTo("1500000");
        assertThat(response.order().shippingFee()).isEqualByComparingTo("25000");
        assertThat(response.order().totalAmount()).isEqualByComparingTo("1525000");
        assertThat(response.order().depositAmount()).isEqualByComparingTo("450000");
        assertThat(response.order().remainingAmount()).isEqualByComparingTo("1075000");
        assertThat(response.order().paymentExpiresAt()).isEqualTo(NOW.plus(15, ChronoUnit.MINUTES));

        verify(paymentApi).initiatePayment(
                eq(99L), eq(response.order().orderCode()), eq(PaymentMethod.SEPAY),
                org.mockito.ArgumentMatchers.argThat(a -> a.compareTo(new BigDecimal("450000")) == 0));
        verify(inventoryReservationService).consumeReservations("res-tok", 99L);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<OrderItem>> itemsCaptor = ArgumentCaptor.forClass(List.class);
        verify(orderItemRepository).saveAll(itemsCaptor.capture());
        assertThat(itemsCaptor.getValue()).hasSize(1);
        assertThat(itemsCaptor.getValue().get(0).getFulfillmentGroup()).isEqualTo("PREORDER");
        verify(cartApi).clearCartByUserId(USER_ID);
    }

    @Test
    void placeOrder_preorderCod_throws400PreorderRequiresSepay() {
        stubCustomer();
        stubAddress();
        when(cartApi.getCartItemsForCheckout(USER_ID)).thenReturn(List.of(new CartCheckoutItem(10L, 10L, 1)));
        when(catalogApi.findVariantSnapshots(List.of(10L)))
                .thenReturn(Map.of(10L, preorderSnapshot(new BigDecimal("1500000"), 30)));

        assertThatThrownBy(() -> placementService.placeOrder(
                "uid-1",
                new PlaceOrderRequest(5L, null, null, null, PaymentMethod.COD, null),
                null))
                .isInstanceOf(BadRequestException.class)
                .extracting("code").isEqualTo("PREORDER_REQUIRES_SEPAY");

        verify(orderRepository, never()).saveAndFlush(any());
        verify(catalogApi, never()).decreaseStockOrThrow(
                any(), org.mockito.ArgumentMatchers.anyInt(), any(), anyString(), anyString(), any(), any());
    }

    @Test
    void placeOrder_standardCodWithReservation_consumesReservationInSameTransaction() {
        stubCustomer();
        stubAddress();
        when(cartApi.getCartItemsForCheckout(USER_ID)).thenReturn(List.of(new CartCheckoutItem(10L, 10L, 1)));
        when(catalogApi.findVariantSnapshots(List.of(10L)))
                .thenReturn(Map.of(10L, standardSnapshot(new BigDecimal("1500000"))));
        ProductVariant variant = lockedVariant(10);
        when(inventoryReservationService.lockVariantsInOrder(List.of(10L))).thenReturn(Map.of(10L, variant));
        when(inventoryReservationService.computeAvailableStock(variant, "res-tok", NOW)).thenReturn(10);
        stubOrderPersist();
        when(paymentApi.initiatePayment(eq(99L), anyString(), eq(PaymentMethod.COD), any()))
                .thenReturn(new PaymentSessionResponse(PaymentMethod.COD, false, null, null));

        PlaceOrderResponse response = placementService.placeOrder(
                "uid-1",
                new PlaceOrderRequest(5L, null, null, null, PaymentMethod.COD, null,
                        null, null, null, "res-tok"),
                null
        );

        assertThat(response.order().orderType()).isEqualTo("STANDARD");
        assertThat(response.order().depositAmount()).isEqualByComparingTo("0");
        assertThat(response.order().remainingAmount()).isEqualByComparingTo("0");
        verify(inventoryReservationService).consumeReservations("res-tok", 99L);
        verify(paymentApi).initiatePayment(99L, response.order().orderCode(), PaymentMethod.COD, new BigDecimal("1525000"));
        verify(cartApi).clearCartByUserId(USER_ID);
    }

    @Test
    void placeOrder_reservationLeavesInsufficientStock_throws409BeforeDeducting() {
        stubCustomer();
        stubAddress();
        when(cartApi.getCartItemsForCheckout(USER_ID)).thenReturn(List.of(new CartCheckoutItem(10L, 10L, 2)));
        when(catalogApi.findVariantSnapshots(List.of(10L)))
                .thenReturn(Map.of(10L, standardSnapshot(new BigDecimal("1500000"))));
        ProductVariant variant = lockedVariant(2);
        when(inventoryReservationService.lockVariantsInOrder(List.of(10L))).thenReturn(Map.of(10L, variant));
        when(inventoryReservationService.computeAvailableStock(variant, "res-tok", NOW)).thenReturn(1);

        assertThatThrownBy(() -> placementService.placeOrder(
                "uid-1",
                new PlaceOrderRequest(5L, null, null, null, PaymentMethod.COD, null,
                        null, null, null, "res-tok"),
                null))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("INSUFFICIENT_STOCK");
        verify(catalogApi, never()).decreaseStockOrThrow(
                any(), org.mockito.ArgumentMatchers.anyInt(), any(), anyString(), anyString(), any(), any());
    }

    private Order giftShadowOrder(OrderStatus status, PaymentStatus paymentStatus) {
        Order order = Order.builder()
                .orderCode("SO-2026-GIFT0001")
                .userId(USER_ID)
                .status(status)
                .paymentMethod(PaymentMethod.SEPAY)
                .paymentStatus(paymentStatus)
                .subtotal(new BigDecimal("1500000"))
                .totalAmount(new BigDecimal("1500000"))
                .recipientName("Tran Binh")
                .recipientPhone("PENDING_CLAIM")
                .shippingAddressSnapshot("Chờ người nhận nhập địa chỉ")
                .orderType("GIFT")
                .build();
        order.setId(500L);
        return order;
    }

    @Test
    void cancelMyOrder_paidGiftShadowOrder_throws409GiftOrderLocked() {
        stubCustomer();
        Order order = giftShadowOrder(OrderStatus.PENDING, PaymentStatus.PAID);
        when(orderRepository.findByOrderCodeForUpdate("SO-2026-GIFT0001")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> lifecycleService.cancelMyOrder(
                "uid-1", "SO-2026-GIFT0001", new CancelOrderRequest("Đổi ý")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("GIFT_ORDER_LOCKED");

        verify(orderRepository, never()).save(any());
        verify(paymentApi, never()).markOrderPaymentsTerminal(any(), any());
        verify(catalogApi, never()).increaseStock(
                any(), org.mockito.ArgumentMatchers.anyInt(), any(), anyString(), anyString(), any(), anyString());
    }

    @Test
    void updateShippingAddress_paidGiftShadowOrder_throws409GiftOrderLocked() {
        stubCustomer();
        Order order = giftShadowOrder(OrderStatus.PENDING, PaymentStatus.PAID);
        when(orderRepository.findByOrderCodeForUpdate("SO-2026-GIFT0001")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> lifecycleService.updateShippingAddress(
                "SO-2026-GIFT0001", "uid-1",
                new UpdateShippingAddressRequest("Tran Binh", "0901234567", "12 Le Loi", null)))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("GIFT_ORDER_LOCKED");

        verify(orderRepository, never()).save(any());
        assertThat(order.getShippingAddressSnapshot()).isEqualTo("Chờ người nhận nhập địa chỉ");
    }

    @Test
    void cancelMyOrder_unpaidGiftShadowOrder_isAllowed() {
        stubCustomer();
        Order order = giftShadowOrder(OrderStatus.PENDING, PaymentStatus.UNPAID);
        when(orderRepository.findByOrderCodeForUpdate("SO-2026-GIFT0001")).thenReturn(Optional.of(order));
        when(orderItemRepository.findByOrderIdOrderByIdAsc(500L)).thenReturn(List.of());
        when(shipmentRepository.findByOrderIdOrderByCreatedAtAscIdAsc(500L)).thenReturn(List.of());
        when(historyRepository.findByOrderIdOrderByCreatedAtAscIdAsc(500L)).thenReturn(List.of());

        var result = lifecycleService.cancelMyOrder(
                "uid-1", "SO-2026-GIFT0001", new CancelOrderRequest("Đổi ý"));

        assertThat(result.status()).isEqualTo(OrderStatus.CANCELLED);
        verify(orderRepository).save(order);
    }

    @Test
    void createShipment_giftShadowOrderAwaitingClaim_throws409GiftPendingClaim() {
        when(identityApi.requireActiveUser("staff-1"))
                .thenReturn(new AuthenticatedUser(2L, "staff-1", "staff@snidel.vn", "Staff", "STAFF", false));
        Order order = giftShadowOrder(OrderStatus.PENDING, PaymentStatus.PAID);
        when(orderRepository.findByOrderCodeForUpdate("SO-2026-GIFT0001")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> fulfillmentService.createShipment(
                "staff-1", "SO-2026-GIFT0001", new UpsertShipmentRequest("GHN", null, null, null)))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("GIFT_PENDING_CLAIM");

        verify(shipmentRepository, never()).saveAndFlush(any());
    }

    private Order preorderPartiallyPaidOrder() {
        Order order = Order.builder()
                .orderCode("SO-2026-PRE00001")
                .userId(USER_ID)
                .status(OrderStatus.PENDING)
                .paymentMethod(PaymentMethod.SEPAY)
                .paymentStatus(PaymentStatus.PARTIALLY_PAID)
                .subtotal(new BigDecimal("1500000"))
                .totalAmount(new BigDecimal("1525000"))
                .depositAmount(new BigDecimal("450000"))
                .remainingAmount(new BigDecimal("1075000"))
                .orderType("PREORDER")
                .recipientName("Anh")
                .recipientPhone("0909123456")
                .shippingAddressSnapshot("72 Le Thanh Ton")
                .build();
        order.setId(30L);
        return order;
    }

    @Test
    void requestPreorderBalance_partiallyPaid_createsBalanceSessionSetsDueAtAndNotifies() {
        Order order = preorderPartiallyPaidOrder();
        when(orderRepository.findByOrderCodeForUpdate("SO-2026-PRE00001")).thenReturn(Optional.of(order));
        PaymentSessionResponse session = new PaymentSessionResponse(
                PaymentMethod.SEPAY, true, "https://checkout/bal", Map.of());
        when(paymentApi.initiateBalancePayment(30L, "SO-2026-PRE00001", new BigDecimal("1075000")))
                .thenReturn(session);

        PaymentSessionResponse result = lifecycleService.requestPreorderBalance(null, "SO-2026-PRE00001");

        assertThat(result).isSameAs(session);
        assertThat(order.getBalanceDueAt()).isEqualTo(NOW.plus(48, ChronoUnit.HOURS));
        verify(orderRepository).save(order);
        verify(notificationChannelFactory).dispatchAll(
                eq(USER_ID),
                isNull(),
                eq(NotificationType.PREORDER_BALANCE_DUE),
                anyString(),
                anyString(),
                eq("SO-2026-PRE00001"));
    }

    @Test
    void requestPreorderBalance_nonPreorder_throws409NotPreorder() {
        Order order = preorderPartiallyPaidOrder();
        order.setOrderType("STANDARD");
        when(orderRepository.findByOrderCodeForUpdate("SO-2026-PRE00001")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> lifecycleService.requestPreorderBalance(null, "SO-2026-PRE00001"))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("NOT_PREORDER_ORDER");
        verify(paymentApi, never()).initiateBalancePayment(any(), anyString(), any());
    }

    @Test
    void requestPreorderBalance_notPartiallyPaid_throws409BalanceNotDue() {
        Order order = preorderPartiallyPaidOrder();
        order.setPaymentStatus(PaymentStatus.UNPAID);
        when(orderRepository.findByOrderCodeForUpdate("SO-2026-PRE00001")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> lifecycleService.requestPreorderBalance(null, "SO-2026-PRE00001"))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("PREORDER_BALANCE_NOT_DUE");
        verify(paymentApi, never()).initiateBalancePayment(any(), anyString(), any());
    }
}
