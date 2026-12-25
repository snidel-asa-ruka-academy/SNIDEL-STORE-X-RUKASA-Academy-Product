package com.snidel.store.order.service;

import com.snidel.store.cart.api.CartApi;
import com.snidel.store.cart.api.CartCheckoutItem;
import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.api.VariantSnapshot;
import com.snidel.store.identity.api.AddressSnapshot;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.dto.request.GuestOrderItemInput;
import com.snidel.store.order.dto.request.PlaceGuestOrderRequest;
import com.snidel.store.order.dto.request.PlaceOrderRequest;
import com.snidel.store.order.dto.response.OrderDetailResponse;
import com.snidel.store.order.dto.response.PlaceOrderResponse;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.service.ShippingFeeCalculator;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.payment.api.PaymentApi;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.shared.config.SePayProperties;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.voucher.api.AppliedVoucher;
import com.snidel.store.voucher.api.VoucherApi;
import com.snidel.store.voucher.entity.VoucherUsage;
import com.snidel.store.voucher.domain.DiscountType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderPlacementVoucherTest {

    @Mock private OrderRepository orderRepository;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private OrderSupport orderSupport;
    @Mock private IdentityApi identityApi;
    @Mock private CatalogApi catalogApi;
    @Mock private CartApi cartApi;
    @Mock private PaymentApi paymentApi;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private TransactionTemplate transactionTemplate;
    @Mock private VoucherApi voucherApi;

    private OrderPlacementService placementService;

    @BeforeEach
    void setUp() {
        SePayProperties props = new SePayProperties(
                "merchant", "secret", "https://pay-sandbox.sepay.vn/v1/checkout/init", 300, 30);
        placementService = new OrderPlacementService(
                orderRepository,
                orderItemRepository,
                orderSupport,
                identityApi,
                catalogApi,
                cartApi,
                paymentApi,
                props,
                eventPublisher,
                transactionTemplate,
                Clock.systemUTC(),
                voucherApi,
                new ShippingFeeCalculator()
        );
        lenient().when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
        lenient().when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(99L);
            return o;
        });
        lenient().when(orderSupport.buildOrderDetail(any(Order.class))).thenReturn(sampleDetail());
    }

    private static OrderDetailResponse sampleDetail() {
        return new OrderDetailResponse(
                "SO-2026-100001", OrderStatus.PENDING, PaymentMethod.COD, PaymentStatus.UNPAID, null,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                "Anh", "0909123456", "Q1", null, null, null,
                List.of(), List.of(), List.of(), Instant.parse("2026-12-24T10:00:00Z"));
    }

    private static VariantSnapshot variant(Long id, BigDecimal price) {
        return new VariantSnapshot(id, 100L + id, "Item " + id, "item-" + id, "SKU-" + id,
                "Ivory", "FREE", null, price, 10, true);
    }

    @Test
    void placeOrder_withFixedVoucher_appliesDiscountAndStoresVoucherCode() {
        when(identityApi.requireActiveUser("uid-1"))
                .thenReturn(new AuthenticatedUser(1L, "uid-1", "a@snidel.vn", "Anh", "CUSTOMER", false));
        when(cartApi.getCartItemsForCheckout(1L)).thenReturn(List.of(new CartCheckoutItem(1L, 10L, 1)));
        when(identityApi.findAddressSnapshot(1L, 5L))
                .thenReturn(Optional.of(new AddressSnapshot(5L, "Anh", "0909123456", "72 Le Thanh Ton, Q1")));
        when(catalogApi.findVariantSnapshots(anyCollection())).thenReturn(Map.of(
                10L, variant(10L, new BigDecimal("2500000"))));
        when(voucherApi.applyAndConsumeForOrder(
                "SNIDEL200", new BigDecimal("2500000"), BigDecimal.ZERO, 1L, null))
                .thenReturn(new AppliedVoucher("SNIDEL200", DiscountType.FIXED,
                        new BigDecimal("200000"), BigDecimal.ZERO));
        when(paymentApi.initiatePayment(eq(99L), any(), eq(PaymentMethod.COD), eq(new BigDecimal("2300000"))))
                .thenReturn(new PaymentSessionResponse(PaymentMethod.COD, false, null, null));

        PlaceOrderResponse res = placementService.placeOrder(
                "uid-1",
                new PlaceOrderRequest(5L, null, null, null, PaymentMethod.COD, null, " SNIDEL200 "),
                null
        );

        assertThat(res).isNotNull();
        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).saveAndFlush(captor.capture());
        Order saved = captor.getValue();
        assertThat(saved.getVoucherCode()).isEqualTo("SNIDEL200");
        assertThat(saved.getSubtotal()).isEqualByComparingTo("2500000");
        assertThat(saved.getShippingFee()).isEqualByComparingTo("0");
        assertThat(saved.getDiscountAmount()).isEqualByComparingTo("200000");
        assertThat(saved.getTotalAmount()).isEqualByComparingTo("2300000");
        verify(voucherApi).applyAndConsumeForOrder(
                "SNIDEL200", new BigDecimal("2500000"), BigDecimal.ZERO, 1L, null);
        verify(voucherApi).recordVoucherUsage("SNIDEL200", 99L, 1L, null, new BigDecimal("200000"));
    }

    @Test
    void placeGuestOrder_withFreeshipVoucher_reducesShippingFee() {
        when(catalogApi.findVariantSnapshots(anyCollection())).thenReturn(Map.of(
                10L, variant(10L, new BigDecimal("1500000"))));
        when(voucherApi.applyAndConsumeForOrder(
                "FREESHIP", new BigDecimal("1500000"), new BigDecimal("35000"), null, "guest@snidel.vn"))
                .thenReturn(new AppliedVoucher("FREESHIP", DiscountType.FREESHIP,
                        BigDecimal.ZERO, new BigDecimal("35000")));
        when(paymentApi.initiatePayment(eq(99L), any(), eq(PaymentMethod.COD), eq(new BigDecimal("1500000"))))
                .thenReturn(new PaymentSessionResponse(PaymentMethod.COD, false, null, null));

        PlaceGuestOrderRequest request = new PlaceGuestOrderRequest(
                "guest@snidel.vn", "0909123456", "My", "0909123456", "Q1",
                PaymentMethod.COD, null, List.of(new GuestOrderItemInput(10L, 1)), "FREESHIP");

        PlaceOrderResponse res = placementService.placeGuestOrder(request, null);

        assertThat(res).isNotNull();
        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).saveAndFlush(captor.capture());
        Order saved = captor.getValue();
        assertThat(saved.getVoucherCode()).isEqualTo("FREESHIP");
        assertThat(saved.getShippingFee()).isEqualByComparingTo("0");
        assertThat(saved.getDiscountAmount()).isEqualByComparingTo("0");
        assertThat(saved.getTotalAmount()).isEqualByComparingTo("1500000");
        verify(voucherApi).recordVoucherUsage("FREESHIP", 99L, null, "guest@snidel.vn", new BigDecimal("35000"));
    }

    @Test
    void placeOrder_withInvalidVoucher_propagatesBadRequestAndDoesNotSaveOrder() {
        when(identityApi.requireActiveUser("uid-1"))
                .thenReturn(new AuthenticatedUser(1L, "uid-1", "a@snidel.vn", "Anh", "CUSTOMER", false));
        when(cartApi.getCartItemsForCheckout(1L)).thenReturn(List.of(new CartCheckoutItem(1L, 10L, 1)));
        when(identityApi.findAddressSnapshot(1L, 5L))
                .thenReturn(Optional.of(new AddressSnapshot(5L, "Anh", "0909123456", "72 Le Thanh Ton, Q1")));
        when(catalogApi.findVariantSnapshots(anyCollection())).thenReturn(Map.of(
                10L, variant(10L, new BigDecimal("1000000"))));
        when(voucherApi.applyAndConsumeForOrder(
                "EXPIRED", new BigDecimal("1000000"), new BigDecimal("35000"), 1L, null))
                .thenThrow(new BadRequestException("VOUCHER_INVALID", "Mã giảm giá đã hết hạn.", "voucherCode"));

        assertThatThrownBy(() -> placementService.placeOrder(
                "uid-1",
                new PlaceOrderRequest(5L, null, null, null, PaymentMethod.COD, null, "EXPIRED"),
                null))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("hết hạn");

        verify(orderRepository, never()).saveAndFlush(any(Order.class));
    }

    @Test
    void placeOrder_withoutVoucher_doesNotCallVoucherApi() {
        when(identityApi.requireActiveUser("uid-1"))
                .thenReturn(new AuthenticatedUser(1L, "uid-1", "a@snidel.vn", "Anh", "CUSTOMER", false));
        when(cartApi.getCartItemsForCheckout(1L)).thenReturn(List.of(new CartCheckoutItem(1L, 10L, 1)));
        when(identityApi.findAddressSnapshot(1L, 5L))
                .thenReturn(Optional.of(new AddressSnapshot(5L, "Anh", "0909123456", "72 Le Thanh Ton, Q1")));
        when(catalogApi.findVariantSnapshots(anyCollection())).thenReturn(Map.of(
                10L, variant(10L, new BigDecimal("1000000"))));
        when(paymentApi.initiatePayment(eq(99L), any(), eq(PaymentMethod.COD), eq(new BigDecimal("1035000"))))
                .thenReturn(new PaymentSessionResponse(PaymentMethod.COD, false, null, null));

        PlaceOrderResponse res = placementService.placeOrder(
                "uid-1",
                new PlaceOrderRequest(5L, null, null, null, PaymentMethod.COD, null),
                null
        );

        assertThat(res).isNotNull();
        verify(voucherApi, never()).applyAndConsumeForOrder(any(), any(), any(), any(), any());
        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).saveAndFlush(captor.capture());
        Order saved = captor.getValue();
        assertThat(saved.getVoucherCode()).isNull();
        assertThat(saved.getDiscountAmount()).isEqualByComparingTo("0");
        assertThat(saved.getShippingFee()).isEqualByComparingTo("35000");
        assertThat(saved.getTotalAmount()).isEqualByComparingTo("1035000");
    }

    @Test
    void placeOrder_withVoucher_usageRecordingFailureStillPlacesOrder() {
        when(identityApi.requireActiveUser("uid-1"))
                .thenReturn(new AuthenticatedUser(1L, "uid-1", "a@snidel.vn", "Anh", "CUSTOMER", false));
        when(cartApi.getCartItemsForCheckout(1L)).thenReturn(List.of(new CartCheckoutItem(1L, 10L, 1)));
        when(identityApi.findAddressSnapshot(1L, 5L))
                .thenReturn(Optional.of(new AddressSnapshot(5L, "Anh", "0909123456", "72 Le Thanh Ton, Q1")));
        when(catalogApi.findVariantSnapshots(anyCollection())).thenReturn(Map.of(
                10L, variant(10L, new BigDecimal("2500000"))));
        when(voucherApi.applyAndConsumeForOrder(
                "SNIDEL200", new BigDecimal("2500000"), BigDecimal.ZERO, 1L, null))
                .thenReturn(new AppliedVoucher("SNIDEL200", DiscountType.FIXED,
                        new BigDecimal("200000"), BigDecimal.ZERO));
        doThrow(new IllegalStateException("ledger down"))
                .when(voucherApi).recordVoucherUsage(anyString(), anyLong(), any(), any(), any());

        assertThatThrownBy(() -> placementService.placeOrder(
                "uid-1",
                new PlaceOrderRequest(5L, null, null, null, PaymentMethod.COD, null, "SNIDEL200"),
                null))
                .isInstanceOf(IllegalStateException.class);

        verify(orderRepository).saveAndFlush(any(Order.class));
    }
}
