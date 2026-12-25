package com.snidel.store.inventory.controller;

import com.snidel.store.inventory.dto.request.CreateReservationRequest;
import com.snidel.store.inventory.dto.response.ReservationResponse;
import com.snidel.store.inventory.dto.response.ReservationStatusResponse;
import com.snidel.store.inventory.service.InventoryReservationService;
import com.snidel.store.order.service.GuestOrderRateLimiter;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.shared.exception.TooManyRequestsException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ReservationController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class ReservationControllerTest {

    private static final String TOKEN = "a".repeat(64);
    private static final Instant EXPIRES_AT = Instant.parse("2026-12-01T10:15:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InventoryReservationService reservationService;

    @MockitoBean
    private GuestOrderRateLimiter guestOrderRateLimiter;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void createReservation_validBody_returns201() throws Exception {
        when(reservationService.createReservation(any(CreateReservationRequest.class)))
                .thenReturn(new ReservationResponse(TOKEN, EXPIRES_AT, 900L, List.of(
                        new ReservationResponse.ReservationItemResponse(11L, 1, 4))));

        mockMvc.perform(post("/api/v1/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"checkoutSessionKey":"sess-1","items":[{"variantId":11,"quantity":1}]}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reservationToken").value(TOKEN))
                .andExpect(jsonPath("$.ttlSeconds").value(900))
                .andExpect(jsonPath("$.items[0].variantId").value(11))
                .andExpect(jsonPath("$.items[0].reservedQty").value(1))
                .andExpect(jsonPath("$.items[0].availableAfter").value(4));

        verify(guestOrderRateLimiter).assertAllowed(anyString());
    }

    @Test
    void createReservation_invalidBody_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"checkoutSessionKey":"sess-1","items":[]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(reservationService);
    }

    @Test
    void createReservation_insufficientStock_returns409() throws Exception {
        when(reservationService.createReservation(any(CreateReservationRequest.class)))
                .thenThrow(new ConflictException("INSUFFICIENT_STOCK", "Số lượng sản phẩm trong kho không đủ.", "items"));

        mockMvc.perform(post("/api/v1/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"checkoutSessionKey":"sess-1","items":[{"variantId":11,"quantity":5}]}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
    }

    @Test
    void createReservation_rateLimited_returns429() throws Exception {
        doThrow(new TooManyRequestsException(30, "Quá nhiều yêu cầu."))
                .when(guestOrderRateLimiter).assertAllowed(anyString());

        mockMvc.perform(post("/api/v1/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"checkoutSessionKey":"sess-1","items":[{"variantId":11,"quantity":1}]}
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        verifyNoInteractions(reservationService);
    }

    @Test
    void getReservation_found_returns200() throws Exception {
        when(reservationService.getReservation(TOKEN))
                .thenReturn(new ReservationStatusResponse(TOKEN, "ACTIVE", EXPIRES_AT, 600L));

        mockMvc.perform(get("/api/v1/reservations/{token}", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationToken").value(TOKEN))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.remainingSeconds").value(600));
    }

    @Test
    void getReservation_missing_returns404() throws Exception {
        when(reservationService.getReservation("missing"))
                .thenThrow(new NotFoundException("RESERVATION_NOT_FOUND", "Không tìm thấy phiếu giữ chỗ tồn kho."));

        mockMvc.perform(get("/api/v1/reservations/{token}", "missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_FOUND"));
    }

    @Test
    void releaseReservation_returns204() throws Exception {
        mockMvc.perform(delete("/api/v1/reservations/{token}", TOKEN))
                .andExpect(status().isNoContent());

        verify(reservationService).releaseReservation(TOKEN);
    }
}
