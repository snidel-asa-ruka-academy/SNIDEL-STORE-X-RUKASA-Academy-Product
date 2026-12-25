package com.snidel.store.order.controller;

import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.dto.response.OrderDetailResponse;
import com.snidel.store.order.dto.response.PlaceOrderResponse;
import com.snidel.store.order.service.GuestOrderRateLimiter;
import com.snidel.store.order.service.OrderLifecycleService;
import com.snidel.store.order.service.OrderPlacementService;
import com.snidel.store.order.service.OrderQueryService;
import com.snidel.store.order.service.ShippingFeeCalculator;
import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.payment.dto.response.PaymentStatusResponse;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = OrderController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, ShippingFeeCalculator.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-asa-ruka-store",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class OrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderPlacementService orderPlacementService;
    @MockitoBean
    private OrderQueryService orderQueryService;
    @MockitoBean
    private OrderLifecycleService orderLifecycleService;
    @MockitoBean
    private GuestOrderRateLimiter guestOrderRateLimiter;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    private PlaceOrderResponse samplePlaceResponse() {
        OrderDetailResponse order = new OrderDetailResponse(
                "SO-2026-100001",
                OrderStatus.PENDING,
                PaymentMethod.COD,
                PaymentStatus.UNPAID,
                null,
                new BigDecimal("3490000"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                new BigDecimal("3490000"),
                "Anh",
                "0909123456",
                "72 Le Thanh Ton",
                null,
                null,
                null,
                List.of(),
                List.of(),
                List.of(),
                Instant.parse("2026-12-13T08:00:00Z")
        );
        return new PlaceOrderResponse(order, new PaymentSessionResponse(PaymentMethod.COD, false, null, null));
    }

    @Test
    void listOrders_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/orders"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(orderPlacementService, orderQueryService, orderLifecycleService);
    }

    @Test
    void placeOrder_withJwt_returns201() throws Exception {
        when(orderPlacementService.placeOrder(eq("uid-1"), any(), eq("idem-abc"))).thenReturn(samplePlaceResponse());

        mockMvc.perform(post("/api/v1/orders")
                        .with(jwt().jwt(j -> j.subject("uid-1")))
                        .header("Idempotency-Key", "idem-abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":1,\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.order.orderCode").value("SO-2026-100001"));
    }

    @Test
    void placeGuestOrder_publicEndpoint_returns201() throws Exception {
        when(orderPlacementService.placeGuestOrder(any(), any())).thenReturn(samplePlaceResponse());

        mockMvc.perform(post("/api/v1/orders/guest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "guestEmail": "guest@snidel.vn",
                                  "guestPhone": "0909123456",
                                  "recipientName": "My",
                                  "recipientPhone": "0909123456",
                                  "shippingAddress": "72 Le Thanh Ton, Q1",
                                  "paymentMethod": "COD",
                                  "items": [{"variantId": 1, "quantity": 1}]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.order.orderCode").value("SO-2026-100001"));
    }

    @Test
    void updateShippingAddress_withJwt_returns200() throws Exception {
        when(orderLifecycleService.updateShippingAddress(eq("SO-2026-100001"), eq("uid-1"), any()))
                .thenReturn(samplePlaceResponse().order());

        mockMvc.perform(patch("/api/v1/orders/SO-2026-100001/shipping-address")
                        .with(jwt().jwt(j -> j.subject("uid-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "recipientName": "My",
                                  "recipientPhone": "0912345678",
                                  "shippingAddress": "1 Le Loi, Q1",
                                  "note": "Giao giờ hành chính"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderCode").value("SO-2026-100001"));
    }

    @Test
    void updateShippingAddress_withInvalidBody_returns400() throws Exception {
        mockMvc.perform(patch("/api/v1/orders/SO-2026-100001/shipping-address")
                        .with(jwt().jwt(j -> j.subject("uid-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"recipientName": " ", "recipientPhone": "", "shippingAddress": ""}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(orderLifecycleService);
    }

    @Test
    void updateShippingAddress_whenNonOwner_returns404() throws Exception {
        when(orderLifecycleService.updateShippingAddress(eq("SO-2026-100001"), eq("uid-1"), any()))
                .thenThrow(new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));

        mockMvc.perform(patch("/api/v1/orders/SO-2026-100001/shipping-address")
                        .with(jwt().jwt(j -> j.subject("uid-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientName\":\"My\",\"recipientPhone\":\"0912345678\",\"shippingAddress\":\"1 Le Loi\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
    }

    @Test
    void updateShippingAddress_whenDispatched_returns409() throws Exception {
        when(orderLifecycleService.updateShippingAddress(eq("SO-2026-100001"), eq("uid-1"), any()))
                .thenThrow(new ConflictException("ORDER_ALREADY_DISPATCHED", "Đơn hàng đã được giao đi."));

        mockMvc.perform(patch("/api/v1/orders/SO-2026-100001/shipping-address")
                        .with(jwt().jwt(j -> j.subject("uid-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientName\":\"My\",\"recipientPhone\":\"0912345678\",\"shippingAddress\":\"1 Le Loi\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_ALREADY_DISPATCHED"));
    }

    @Test
    void guestPaymentStatus_public_returns200_andWrongContactReturns404() throws Exception {
        PaymentStatusResponse status = new PaymentStatusResponse(
                "SO-2026-100001", PaymentMethod.SEPAY, PaymentStatus.PAID, new BigDecimal("3490000"), Instant.now());
        when(orderQueryService.getGuestPaymentStatus(any())).thenReturn(status);

        mockMvc.perform(post("/api/v1/orders/guest/payment-status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderCode\":\"SO-2026-100001\",\"contact\":\"guest@snidel.vn\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("PAID"));

        when(orderQueryService.getGuestPaymentStatus(any()))
                .thenThrow(new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));

        mockMvc.perform(post("/api/v1/orders/guest/payment-status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderCode\":\"SO-2026-100001\",\"contact\":\"wrong@snidel.vn\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
    }

    @Test
    void guestCancel_public_returns200_andInvalidStatusReturns409() throws Exception {
        when(orderLifecycleService.cancelGuestOrder(any())).thenReturn(samplePlaceResponse().order());

        mockMvc.perform(post("/api/v1/orders/guest/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderCode\":\"SO-2026-100001\",\"contact\":\"0909123456\",\"reason\":\"Đổi ý\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderCode").value("SO-2026-100001"));

        when(orderLifecycleService.cancelGuestOrder(any()))
                .thenThrow(new ConflictException("INVALID_ORDER_TRANSITION", "Không thể hủy đơn."));

        mockMvc.perform(post("/api/v1/orders/guest/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderCode\":\"SO-2026-100001\",\"contact\":\"0909123456\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_TRANSITION"));
    }

    @Test
    void guestPaymentRetry_public_returns200_andWrongContactReturns404() throws Exception {
        when(orderLifecycleService.retryGuestPayment(any())).thenReturn(
                new PaymentSessionResponse(PaymentMethod.SEPAY, true, "https://pay.example/abc", null));

        mockMvc.perform(post("/api/v1/orders/guest/payment/retry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderCode\":\"SO-2026-100001\",\"contact\":\"guest@snidel.vn\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkoutUrl").value("https://pay.example/abc"));

        when(orderLifecycleService.retryGuestPayment(any()))
                .thenThrow(new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));

        mockMvc.perform(post("/api/v1/orders/guest/payment/retry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderCode\":\"SO-2026-100001\",\"contact\":\"wrong@snidel.vn\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
    }

    @Test
    void shippingQuote_withJwt_returnsQuote() throws Exception {
        mockMvc.perform(get("/api/v1/orders/shipping-quote")
                        .with(jwt().jwt(j -> j.subject("uid-1")))
                        .param("subtotal", "1000000")
                        .param("province", "TP. Hồ Chí Minh")
                        .param("method", "STANDARD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shippingMethod").value("STANDARD"))
                .andExpect(jsonPath("$.zone").value("INNER_CITY"))
                .andExpect(jsonPath("$.shippingFee").value(25000))
                .andExpect(jsonPath("$.estimatedDays").value("2–3 ngày"));
    }

    @Test
    void shippingQuote_withoutToken_returns200() throws Exception {
        mockMvc.perform(get("/api/v1/orders/shipping-quote")
                        .param("subtotal", "1000000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shippingMethod").value("STANDARD"))
                .andExpect(jsonPath("$.zone").value("PROVINCE"))
                .andExpect(jsonPath("$.shippingFee").value(35000));
    }

    @Test
    void shippingQuote_invalidMethodOrNegativeSubtotal_returns400() throws Exception {
        mockMvc.perform(get("/api/v1/orders/shipping-quote")
                        .with(jwt().jwt(j -> j.subject("uid-1")))
                        .param("subtotal", "1000000")
                        .param("method", "DRONE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SHIPPING_METHOD"));

        mockMvc.perform(get("/api/v1/orders/shipping-quote")
                        .with(jwt().jwt(j -> j.subject("uid-1")))
                        .param("subtotal", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SUBTOTAL"));
    }
}
