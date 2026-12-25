package com.snidel.store.realtime;

import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.order.service.GuestOrderRateLimiter;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.UnauthorizedException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = RealtimeController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class RealtimeControllerTest {

    private static final String ORDER_CODE = "SO-2026-ABCDEFGH";
    private static final String TICKET = "t".repeat(64);
    private static final Instant EXPIRES_AT = Instant.parse("2026-12-01T10:01:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RealtimeTicketService ticketService;

    @MockitoBean
    private RealtimeEventHub eventHub;

    @MockitoBean
    private IdentityApi identityApi;

    @MockitoBean
    private OrderRepository orderRepository;

    @MockitoBean
    private GuestOrderRateLimiter guestOrderRateLimiter;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static Order order(Long userId, String guestEmail, String guestPhone) {
        Order order = Order.builder()
                .orderCode(ORDER_CODE)
                .userId(userId)
                .guestEmail(guestEmail)
                .guestPhone(guestPhone)
                .status(OrderStatus.PENDING)
                .paymentMethod(PaymentMethod.SEPAY)
                .paymentStatus(PaymentStatus.UNPAID)
                .subtotal(new java.math.BigDecimal("1500000"))
                .totalAmount(new java.math.BigDecimal("1500000"))
                .recipientName("Tran Binh")
                .recipientPhone("0901234567")
                .shippingAddressSnapshot("12 Le Loi")
                .build();
        order.setId(500L);
        return order;
    }

    private static AuthenticatedUser user(long id) {
        return new AuthenticatedUser(id, "fire-uid-1", "an@example.com", "Nguyen An", "CUSTOMER", false);
    }

    @Test
    void orderStream_missingTicket_returns401() throws Exception {
        doThrow(new UnauthorizedException("INVALID_REALTIME_TICKET", "Thiếu mã truy cập realtime."))
                .when(ticketService).consume(isNull(), eq(RealtimeTicketService.SCOPE_ORDER), eq(ORDER_CODE));

        mockMvc.perform(get("/api/v1/realtime/orders/{code}/stream", ORDER_CODE))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REALTIME_TICKET"));
        verifyNoInteractions(eventHub);
    }

    @Test
    void orderStream_reusedTicket_returns401() throws Exception {
        doThrow(new UnauthorizedException("INVALID_REALTIME_TICKET", "Mã truy cập realtime không hợp lệ hoặc đã được sử dụng."))
                .when(ticketService).consume(eq(TICKET), eq(RealtimeTicketService.SCOPE_ORDER), eq(ORDER_CODE));

        mockMvc.perform(get("/api/v1/realtime/orders/{code}/stream", ORDER_CODE).param("ticket", TICKET))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REALTIME_TICKET"));
        verifyNoInteractions(eventHub);
    }

    @Test
    void orderStream_validTicket_setsSseHeadersAndSubscribes() throws Exception {
        when(eventHub.subscribeOrder(ORDER_CODE)).thenReturn(new SseEmitter(300_000L));

        mockMvc.perform(get("/api/v1/realtime/orders/{code}/stream", ORDER_CODE).param("ticket", TICKET))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Accel-Buffering", "no"))
                .andExpect(header().string("Cache-Control", "no-cache, no-transform"));

        verify(ticketService).consume(TICKET, RealtimeTicketService.SCOPE_ORDER, ORDER_CODE);
        verify(eventHub).subscribeOrder(ORDER_CODE);
    }

    @Test
    void adminStream_validTicket_setsSseHeadersAndSubscribes() throws Exception {
        when(eventHub.subscribeAdmin()).thenReturn(new SseEmitter(900_000L));

        mockMvc.perform(get("/api/v1/admin/realtime/stream").param("ticket", TICKET))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Accel-Buffering", "no"))
                .andExpect(header().string("Cache-Control", "no-cache, no-transform"));

        verify(ticketService).consume(TICKET, RealtimeTicketService.SCOPE_ADMIN, null);
        verify(eventHub).subscribeAdmin();
    }

    @Test
    void adminStream_missingTicket_returns401() throws Exception {
        doThrow(new UnauthorizedException("INVALID_REALTIME_TICKET", "Thiếu mã truy cập realtime."))
                .when(ticketService).consume(isNull(), eq(RealtimeTicketService.SCOPE_ADMIN), isNull());

        mockMvc.perform(get("/api/v1/admin/realtime/stream"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REALTIME_TICKET"));
        verifyNoInteractions(eventHub);
    }

    @Test
    void issueOrderTicket_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/realtime/orders/{code}/ticket", ORDER_CODE))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(ticketService);
    }

    @Test
    void issueOrderTicket_ownedOrder_returnsTicket() throws Exception {
        when(identityApi.requireActiveUser("fire-uid-1")).thenReturn(user(7L));
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(order(7L, null, null)));
        when(ticketService.issueOrderTicket(ORDER_CODE)).thenReturn(new RealtimeTicketResponse(TICKET, EXPIRES_AT));

        mockMvc.perform(post("/api/v1/realtime/orders/{code}/ticket", ORDER_CODE)
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket").value(TICKET))
                .andExpect(jsonPath("$.expiresAt").exists());
    }

    @Test
    void issueOrderTicket_otherUsersOrder_returns404() throws Exception {
        when(identityApi.requireActiveUser("fire-uid-1")).thenReturn(user(7L));
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(order(8L, null, null)));

        mockMvc.perform(post("/api/v1/realtime/orders/{code}/ticket", ORDER_CODE)
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
        verifyNoInteractions(ticketService);
    }

    @Test
    void issueGuestOrderTicket_matchingEmail_returnsTicket() throws Exception {
        when(orderRepository.findByOrderCode(ORDER_CODE))
                .thenReturn(Optional.of(order(null, "guest@example.com", "0901234567")));
        when(ticketService.issueOrderTicket(ORDER_CODE)).thenReturn(new RealtimeTicketResponse(TICKET, EXPIRES_AT));

        mockMvc.perform(post("/api/v1/orders/guest/realtime-ticket")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderCode":"SO-2026-ABCDEFGH","contact":"guest@example.com"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket").value(TICKET));

        verify(guestOrderRateLimiter).assertAllowed(anyString());
    }

    @Test
    void issueGuestOrderTicket_matchingPhone_returnsTicket() throws Exception {
        when(orderRepository.findByOrderCode(ORDER_CODE))
                .thenReturn(Optional.of(order(null, "guest@example.com", "0901234567")));
        when(ticketService.issueOrderTicket(ORDER_CODE)).thenReturn(new RealtimeTicketResponse(TICKET, EXPIRES_AT));

        mockMvc.perform(post("/api/v1/orders/guest/realtime-ticket")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderCode":"SO-2026-ABCDEFGH","contact":"0901234567"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket").value(TICKET));
    }

    @Test
    void issueGuestOrderTicket_wrongContact_returns404() throws Exception {
        when(orderRepository.findByOrderCode(ORDER_CODE))
                .thenReturn(Optional.of(order(null, "guest@example.com", "0901234567")));

        mockMvc.perform(post("/api/v1/orders/guest/realtime-ticket")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderCode":"SO-2026-ABCDEFGH","contact":"wrong@example.com"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
        verifyNoInteractions(ticketService);
    }

    @Test
    void issueAdminTicket_asCustomer_returns403() throws Exception {
        mockMvc.perform(post("/api/v1/admin/realtime/ticket")
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(ticketService);
    }

    @Test
    void issueAdminTicket_asStaff_returnsTicket() throws Exception {
        when(ticketService.issueAdminTicket()).thenReturn(new RealtimeTicketResponse(TICKET, EXPIRES_AT));

        mockMvc.perform(post("/api/v1/admin/realtime/ticket")
                        .with(jwt().jwt(j -> j.subject("staff-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket").value(TICKET));
    }

    @Test
    void issueAdminTicket_asAdmin_returnsTicket() throws Exception {
        when(ticketService.issueAdminTicket()).thenReturn(new RealtimeTicketResponse(TICKET, EXPIRES_AT));

        mockMvc.perform(post("/api/v1/admin/realtime/ticket")
                        .with(jwt().jwt(j -> j.subject("admin-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket").value(TICKET));
    }
}
