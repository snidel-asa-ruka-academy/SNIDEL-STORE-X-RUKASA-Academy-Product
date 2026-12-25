package com.snidel.store.shared.config;

import com.snidel.store.shared.exception.GlobalExceptionHandler;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = SecuritySmokeTest.SmokeController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, SecuritySmokeTest.SmokeController.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class SecuritySmokeTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @RestController
    static class SmokeController {
        @GetMapping("/api/v1/products")
        String publicProducts() {
            return "ok";
        }

        @GetMapping("/api/v1/me")
        String myProfile() {
            return "me";
        }

        @GetMapping("/api/v1/admin/orders")
        String adminOrders() {
            return "admin-orders";
        }

        @GetMapping("/api/v1/admin/users")
        String adminUsers() {
            return "admin-users";
        }

        @GetMapping("/api/v1/lookbooks/referrals/me")
        String referralsMe() {
            return "referrals-me";
        }

        @GetMapping("/api/v1/admin/insights/merchandising")
        String adminInsightsMerchandising() {
            return "insights-merchandising";
        }

        @GetMapping("/api/v1/admin/lookbooks")
        String adminLookbooks() {
            return "admin-lookbooks";
        }

        @GetMapping("/api/v1/orders/shipping-quote")
        String shippingQuote() {
            return "quote-ok";
        }

        @PostMapping({
                "/api/v1/orders/guest/payment-status",
                "/api/v1/orders/guest/cancel",
                "/api/v1/orders/guest/payment/retry"
        })
        String guestOrderActions() {
            return "guest-ok";
        }

        @PostMapping("/api/v1/voice/chat-stream")
        String voiceChatStream() {
            return "stream-ok";
        }

        @GetMapping("/api/v1/realtime/orders/{code}/stream")
        String orderRealtimeStream() {
            return "order-stream-ok";
        }

        @GetMapping("/api/v1/admin/realtime/stream")
        String adminRealtimeStream() {
            return "admin-stream-ok";
        }

        @GetMapping("/api/v1/reservations/{token}")
        String reservationStatus() {
            return "reservation-ok";
        }

        @PostMapping("/api/v1/reservations")
        String createReservation() {
            return "reserve-ok";
        }

        @org.springframework.web.bind.annotation.DeleteMapping("/api/v1/reservations/{token}")
        String releaseReservation() {
            return "release-ok";
        }

        @PostMapping("/api/v1/orders/guest/realtime-ticket")
        String guestRealtimeTicket() {
            return "guest-ticket-ok";
        }

        @PostMapping("/api/v1/realtime/orders/{code}/ticket")
        String orderRealtimeTicket() {
            return "order-ticket-ok";
        }

        @PostMapping("/api/v1/admin/realtime/ticket")
        String adminRealtimeTicket() {
            return "admin-ticket-ok";
        }
    }

    @Test
    void publicCatalogEndpoint_withoutToken_returns200() throws Exception {
        mockMvc.perform(get("/api/v1/products"))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"));
    }

    @Test
    void protectedEndpoint_withoutToken_returns401ProblemDetail() throws Exception {
        mockMvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void adminEndpoint_asCustomer_returns403ProblemDetail() throws Exception {
        mockMvc.perform(get("/api/v1/admin/orders")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void adminUsersEndpoint_asStaff_returns403_andAsAdmin_returns200() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/users")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(content().string("admin-users"));
    }

    @Test
    void lookbooksReferralsMe_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/lookbooks/referrals/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void adminInsightsMerchandising_asStaff_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/insights/merchandising")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void adminLookbooks_asStaff_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/lookbooks")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void shippingQuote_withoutToken_returns200() throws Exception {
        mockMvc.perform(get("/api/v1/orders/shipping-quote")
                        .param("subtotal", "5000000")
                        .param("province", "HCM"))
                .andExpect(status().isOk())
                .andExpect(content().string("quote-ok"));
    }

    @Test
    void guestOrderActions_withoutToken_arePublicNot401() throws Exception {
        for (String path : new String[]{
                "/api/v1/orders/guest/payment-status",
                "/api/v1/orders/guest/cancel",
                "/api/v1/orders/guest/payment/retry"
        }) {
            mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isOk())
                    .andExpect(content().string("guest-ok"));
        }
    }

    @Test
    void voiceChatStream_withoutToken_isPublicNot401Or403() throws Exception {
        mockMvc.perform(post("/api/v1/voice/chat-stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(result -> {
                    int status = result.getResponse().getStatus();
                    if (status == 401 || status == 403) {
                        throw new AssertionError("Expected public access but got " + status);
                    }
                });
    }

    @Test
    void realtimeStreams_withoutToken_arePublicAndReachTicketCheck() throws Exception {
        mockMvc.perform(get("/api/v1/realtime/orders/SO-1/stream"))
                .andExpect(status().isOk())
                .andExpect(content().string("order-stream-ok"));

        mockMvc.perform(get("/api/v1/admin/realtime/stream"))
                .andExpect(status().isOk())
                .andExpect(content().string("admin-stream-ok"));
    }

    @Test
    void realtimeTicketEndpoints_guestIsPublic_butOrderAndAdminRequireAuth() throws Exception {
        mockMvc.perform(post("/api/v1/orders/guest/realtime-ticket")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(content().string("guest-ticket-ok"));

        mockMvc.perform(post("/api/v1/realtime/orders/SO-1/ticket"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/admin/realtime/ticket"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/admin/realtime/ticket")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isOk())
                .andExpect(content().string("admin-ticket-ok"));
    }

    @Test
    void reservationEndpoints_arePublic() throws Exception {
        mockMvc.perform(post("/api/v1/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(content().string("reserve-ok"));

        mockMvc.perform(get("/api/v1/reservations/tok"))
                .andExpect(status().isOk())
                .andExpect(content().string("reservation-ok"));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/v1/reservations/tok"))
                .andExpect(status().isOk())
                .andExpect(content().string("release-ok"));
    }
}
