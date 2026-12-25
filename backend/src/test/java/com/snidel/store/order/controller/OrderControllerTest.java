package com.snidel.store.order.controller;

import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.dto.response.OrderDetailResponse;
import com.snidel.store.order.dto.response.PlaceOrderResponse;
import com.snidel.store.order.service.GuestOrderRateLimiter;
import com.snidel.store.order.service.OrderLifecycleService;
import com.snidel.store.order.service.OrderPlacementService;
import com.snidel.store.order.service.OrderQueryService;
import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;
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
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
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
}
