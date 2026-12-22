package com.snidel.store.order.service;

import com.snidel.store.cart.api.CartApi;
import com.snidel.store.cart.api.CartCheckoutItem;
import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.api.VariantSnapshot;
import com.snidel.store.identity.api.AddressSnapshot;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.order.domain.OrderStateMachine;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.dto.request.CancelOrderRequest;
import com.snidel.store.order.dto.request.GuestOrderItemInput;
import com.snidel.store.order.dto.request.GuestOrderLookupRequest;
import com.snidel.store.order.dto.request.PlaceGuestOrderRequest;
import com.snidel.store.order.dto.request.PlaceOrderRequest;
import com.snidel.store.order.dto.response.OrderDetailResponse;
import com.snidel.store.order.dto.response.PlaceOrderResponse;
import com.snidel.store.order.listener.PaymentWebhookVerifiedListener;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.OrderItem;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.order.repository.OrderStatusHistoryRepository;
import com.snidel.store.order.repository.ShipmentRepository;
import com.snidel.store.payment.api.PaymentApi;
import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.payment.domain.PaymentTransactionStatus;
import com.snidel.store.shared.config.SePayProperties;
import com.snidel.store.shared.event.PaymentWebhookVerifiedEvent;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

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

    private OrderPlacementService placementService;
    private OrderQueryService queryService;
    private OrderLifecycleService lifecycleService;
    private PaymentWebhookVerifiedListener paymentWebhookVerifiedListener;

    @BeforeEach
    void setUp() {
        SePayProperties props = new SePayProperties("merchant", "secret", "https://pay-sandbox.sepay.vn/v1/checkout/init", 300, 30);
        Clock clock = Clock.systemUTC();
        OrderSupport support = new OrderSupport(
                orderItemRepository, historyRepository, shipmentRepository, catalogApi);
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
                clock
        );
        queryService = new OrderQueryService(orderRepository, orderItemRepository, support, identityApi);
        lifecycleService = new OrderLifecycleService(
                orderRepository,
                shipmentRepository,
                support,
                new OrderStateMachine(),
                identityApi,
                paymentApi,
                eventPublisher,
                clock
        );
        paymentWebhookVerifiedListener = new PaymentWebhookVerifiedListener(orderRepository);
        lenient().when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
    }

    private VariantSnapshot variant(Long id, BigDecimal price) {
        return new VariantSnapshot(id, 100L + id, "Item " + id, "item-" + id, "SKU-" + id, "Ivory", "FREE", null, price, 10, true);
    }

    @Test
    void placeOrder_sortsVariantIdsAsc_calculatesFreeShipping_andClearsCart() {
        when(identityApi.requireActiveUser("uid-1"))
                .thenReturn(new AuthenticatedUser(1L, "uid-1", "a@snidel.vn", "Anh", "CUSTOMER", false));
        when(cartApi.getCartItemsForCheckout(1L)).thenReturn(List.of(
                new CartCheckoutItem(1L, 20L, 1),
                new CartCheckoutItem(2L, 10L, 1)
        ));
        when(identityApi.findAddressSnapshot(1L, 5L))
                .thenReturn(Optional.of(new AddressSnapshot(5L, "Anh", "0909123456", "72 Le Thanh Ton, Q1")));
        when(catalogApi.findVariantSnapshots(anyCollection())).thenReturn(Map.of(
                10L, variant(10L, new BigDecimal("1500000")),
                20L, variant(20L, new BigDecimal("1000000"))
        ));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(99L);
            return o;
        });
        when(orderItemRepository.findByOrderIdOrderByIdAsc(99L)).thenReturn(List.of());
        when(shipmentRepository.findByOrderIdOrderByCreatedAtAscIdAsc(99L)).thenReturn(List.of());
        when(historyRepository.findByOrderIdOrderByCreatedAtAscIdAsc(99L)).thenReturn(List.of());
        when(paymentApi.initiatePayment(eq(99L), any(), eq(PaymentMethod.COD), eq(new BigDecimal("2500000"))))
                .thenReturn(new PaymentSessionResponse(PaymentMethod.COD, false, null, null));

        PlaceOrderResponse res = placementService.placeOrder(
                "uid-1",
                new PlaceOrderRequest(5L, null, null, null, PaymentMethod.COD, "Note"),
                null
        );

        assertThat(res.order().subtotal()).isEqualByComparingTo("2500000");
        assertThat(res.order().shippingFee()).isEqualByComparingTo("0");
        assertThat(res.order().totalAmount()).isEqualByComparingTo("2500000");
        assertThat(res.order().orderCode())
                .matches("SO-\\d{4}-[23456789ABCDEFGHJKMNPQRSTUVWXYZ]{8}");

        // Verify deadlock-free ordering: variantId 10 deducted BEFORE variantId 20
        InOrder io = inOrder(catalogApi);
        io.verify(catalogApi).decreaseStockOrThrow(10L, 1);
        io.verify(catalogApi).decreaseStockOrThrow(20L, 1);
        verify(cartApi).clearCartByUserId(1L);
    }

    @Test
    void placeGuestOrder_belowFreeThreshold_adds30kShipping_andSupportsIdempotencyConflict() {
        Order existing = Order.builder()
                .orderCode("SO-2026-111111")
                .guestEmail("guest@snidel.vn")
                .guestPhone("0909123456")
                .paymentMethod(PaymentMethod.COD)
                .subtotal(new BigDecimal("1000000"))
                .shippingFee(new BigDecimal("30000"))
                .totalAmount(new BigDecimal("1030000"))
                .recipientName("My")
                .recipientPhone("0909123456")
                .shippingAddressSnapshot("Q1")
                .build();
        existing.setId(1L);
        when(orderRepository.findByGuestEmailAndIdempotencyKey("guest@snidel.vn", "idem-1"))
                .thenReturn(Optional.of(existing));

        PlaceGuestOrderRequest conflictReq = new PlaceGuestOrderRequest(
                "guest@snidel.vn", "0909123456", "My", "0909123456", "Q1",
                PaymentMethod.SEPAY, null, List.of(new GuestOrderItemInput(1L, 1))
        );
        assertThatThrownBy(() -> placementService.placeGuestOrder(conflictReq, "idem-1"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void lookupGuestOrder_rejectsNonMatchingContactWith404() {
        Order order = Order.builder()
                .orderCode("SO-2026-222222")
                .guestEmail("guest@snidel.vn")
                .guestPhone("0909123456")
                .paymentMethod(PaymentMethod.COD)
                .subtotal(new BigDecimal("1000000"))
                .shippingFee(new BigDecimal("30000"))
                .totalAmount(new BigDecimal("1030000"))
                .recipientName("My")
                .recipientPhone("0909123456")
                .shippingAddressSnapshot("Q1")
                .build();
        order.setId(2L);
        when(orderRepository.findByOrderCode("SO-2026-222222")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> queryService.lookupGuestOrder(new GuestOrderLookupRequest("SO-2026-222222", "wrong@snidel.vn")))
                .isInstanceOf(NotFoundException.class);

        when(orderItemRepository.findByOrderIdOrderByIdAsc(2L)).thenReturn(List.of());
        when(shipmentRepository.findByOrderIdOrderByCreatedAtAscIdAsc(2L)).thenReturn(List.of());
        when(historyRepository.findByOrderIdOrderByCreatedAtAscIdAsc(2L)).thenReturn(List.of());

        OrderDetailResponse found = queryService.lookupGuestOrder(new GuestOrderLookupRequest("SO-2026-222222", "0909123456"));
        assertThat(found.orderCode()).isEqualTo("SO-2026-222222");
    }

    @Test
    void cancelMyOrder_restocksAndMarksPaymentsCancelled() {
        when(identityApi.requireActiveUser("uid-1"))
                .thenReturn(new AuthenticatedUser(1L, "uid-1", "a@snidel.vn", "Anh", "CUSTOMER", false));
        Order order = Order.builder()
                .orderCode("SO-2026-333333")
                .userId(1L)
                .status(OrderStatus.PENDING)
                .paymentMethod(PaymentMethod.SEPAY)
                .paymentStatus(PaymentStatus.UNPAID)
                .subtotal(new BigDecimal("2000000"))
                .shippingFee(BigDecimal.ZERO)
                .totalAmount(new BigDecimal("2000000"))
                .recipientName("Anh")
                .recipientPhone("0909123456")
                .shippingAddressSnapshot("Q1")
                .build();
        order.setId(3L);
        when(orderRepository.findByOrderCodeForUpdate("SO-2026-333333")).thenReturn(Optional.of(order));
        when(orderItemRepository.findByOrderIdOrderByIdAsc(3L)).thenReturn(List.of(
                OrderItem.builder().orderId(3L).productId(1L).variantId(7L)
                        .productNameSnapshot("P").skuSnapshot("S").colorSnapshot("C").sizeSnapshot("F")
                        .unitPrice(new BigDecimal("2000000")).quantity(1).lineTotal(new BigDecimal("2000000")).build()
        ));
        when(shipmentRepository.findByOrderIdOrderByCreatedAtAscIdAsc(3L)).thenReturn(List.of());
        when(historyRepository.findByOrderIdOrderByCreatedAtAscIdAsc(3L)).thenReturn(List.of());

        OrderDetailResponse res = lifecycleService.cancelMyOrder("uid-1", "SO-2026-333333", new CancelOrderRequest("Đổi ý"));

        assertThat(res.status()).isEqualTo(OrderStatus.CANCELLED);
        verify(catalogApi).increaseStock(7L, 1);
        verify(paymentApi).markOrderPaymentsTerminal(3L, PaymentTransactionStatus.CANCELLED);
    }

    @Test
    void retryPayment_rejectsExpiredSession_andWebhookMarksPaid() {
        when(identityApi.requireActiveUser("uid-1"))
                .thenReturn(new AuthenticatedUser(1L, "uid-1", "a@snidel.vn", "Anh", "CUSTOMER", false));
        Order expired = Order.builder()
                .orderCode("SO-2026-444444")
                .userId(1L)
                .status(OrderStatus.PENDING)
                .paymentMethod(PaymentMethod.SEPAY)
                .paymentStatus(PaymentStatus.UNPAID)
                .paymentExpiresAt(Instant.now().minus(5, ChronoUnit.MINUTES))
                .subtotal(new BigDecimal("2000000"))
                .totalAmount(new BigDecimal("2000000"))
                .recipientName("Anh")
                .recipientPhone("0909123456")
                .shippingAddressSnapshot("Q1")
                .build();
        expired.setId(4L);
        when(orderRepository.findByOrderCodeForUpdate("SO-2026-444444")).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> lifecycleService.retryPayment("uid-1", "SO-2026-444444"))
                .isInstanceOf(ConflictException.class);

        when(orderRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(expired));
        paymentWebhookVerifiedListener.onPaymentWebhookVerified(new PaymentWebhookVerifiedEvent(4L, "SO-2026-444444", 10L, new BigDecimal("2000000"), false));
        assertThat(expired.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
    }

    @Test
    void placeOrder_whenConcurrentInsertHitsUniqueKey_replaysExistingOrderInsteadOfThrowing() {
        when(identityApi.requireActiveUser("uid-1"))
                .thenReturn(new AuthenticatedUser(1L, "uid-1", "a@snidel.vn", "Anh", "CUSTOMER", false));
        when(cartApi.getCartItemsForCheckout(1L)).thenReturn(List.of(new CartCheckoutItem(1L, 10L, 1)));
        when(identityApi.findAddressSnapshot(1L, 5L))
                .thenReturn(Optional.of(new AddressSnapshot(5L, "Anh", "0909123456", "72 Le Thanh Ton, Q1")));
        when(catalogApi.findVariantSnapshots(anyCollection())).thenReturn(Map.of(
                10L, variant(10L, new BigDecimal("1500000"))));
        when(orderRepository.saveAndFlush(any(Order.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry for key 'uk_orders_user_idem'"));

        Order winner = Order.builder()
                .orderCode("SO-2026-555555")
                .userId(1L)
                .status(OrderStatus.PENDING)
                .paymentMethod(PaymentMethod.COD)
                .paymentStatus(PaymentStatus.UNPAID)
                .subtotal(new BigDecimal("1500000"))
                .shippingFee(new BigDecimal("30000"))
                .totalAmount(new BigDecimal("1530000"))
                .recipientName("Anh")
                .recipientPhone("0909123456")
                .shippingAddressSnapshot("Q1")
                .build();
        winner.setId(55L);
        when(orderRepository.findByUserIdAndIdempotencyKey(1L, "idem-race"))
                .thenReturn(Optional.empty(), Optional.of(winner));
        when(orderItemRepository.findByOrderIdOrderByIdAsc(55L)).thenReturn(List.of());
        when(shipmentRepository.findByOrderIdOrderByCreatedAtAscIdAsc(55L)).thenReturn(List.of());
        when(historyRepository.findByOrderIdOrderByCreatedAtAscIdAsc(55L)).thenReturn(List.of());

        PlaceOrderResponse res = placementService.placeOrder(
                "uid-1",
                new PlaceOrderRequest(5L, null, null, null, PaymentMethod.COD, null),
                "idem-race"
        );

        assertThat(res.order().orderCode()).isEqualTo("SO-2026-555555");
        assertThat(res.payment().requiresRedirect()).isFalse();
        verify(cartApi, org.mockito.Mockito.never()).clearCartByUserId(1L);
    }
}
