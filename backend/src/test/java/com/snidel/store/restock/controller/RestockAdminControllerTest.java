package com.snidel.store.restock.controller;

import com.snidel.store.restock.dto.response.AdminRestockSubscriptionResponse;
import com.snidel.store.restock.dto.response.RestockVariantSummaryResponse;
import com.snidel.store.restock.entity.RestockStatus;
import com.snidel.store.restock.service.RestockSubscriptionService;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminRestockController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class RestockAdminControllerTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RestockSubscriptionService subscriptionService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static AdminRestockSubscriptionResponse subscription(RestockStatus status) {
        return new AdminRestockSubscriptionResponse(
                1L, 7L, "Áo tweed greige", "ao-tweed-greige", 11L, "SKU-1", "Black", "M",
                0, "a@snidel.vn", status, CREATED_AT, status == RestockStatus.NOTIFIED ? CREATED_AT : null);
    }

    @Test
    void listSubscriptions_asAdmin_returns200() throws Exception {
        when(subscriptionService.listAdminSubscriptions(RestockStatus.WAITING))
                .thenReturn(List.of(subscription(RestockStatus.WAITING)));

        mockMvc.perform(get("/api/v1/admin/restock-subscriptions")
                        .param("status", "WAITING")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].productName").value("Áo tweed greige"))
                .andExpect(jsonPath("$[0].productSlug").value("ao-tweed-greige"))
                .andExpect(jsonPath("$[0].sku").value("SKU-1"))
                .andExpect(jsonPath("$[0].colorName").value("Black"))
                .andExpect(jsonPath("$[0].size").value("M"))
                .andExpect(jsonPath("$[0].currentStock").value(0))
                .andExpect(jsonPath("$[0].email").value("a@snidel.vn"))
                .andExpect(jsonPath("$[0].status").value("WAITING"));
    }

    @Test
    void listSubscriptions_asStaff_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/restock-subscriptions")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(subscriptionService);
    }

    @Test
    void listSubscriptions_asCustomer_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/restock-subscriptions")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(subscriptionService);
    }

    @Test
    void summary_asAdmin_returnsWaitingCounts() throws Exception {
        when(subscriptionService.summarizeWaitingByVariant()).thenReturn(List.of(
                new RestockVariantSummaryResponse(11L, 7L, "Áo tweed greige", "ao-tweed-greige",
                        "SKU-1", "Black", "M", 0, 4L)));

        mockMvc.perform(get("/api/v1/admin/restock-subscriptions/summary")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].variantId").value(11))
                .andExpect(jsonPath("$[0].waitingCount").value(4))
                .andExpect(jsonPath("$[0].currentStock").value(0));
    }

    @Test
    void notifySubscription_asAdmin_returnsNotified() throws Exception {
        when(subscriptionService.notifySubscription(1L)).thenReturn(subscription(RestockStatus.NOTIFIED));

        mockMvc.perform(patch("/api/v1/admin/restock-subscriptions/{id}/notify", 1L)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NOTIFIED"));
        verify(subscriptionService).notifySubscription(1L);
    }

    @Test
    void notifySubscription_unknown_returns404() throws Exception {
        when(subscriptionService.notifySubscription(404L))
                .thenThrow(new NotFoundException("RESTOCK_SUBSCRIPTION_NOT_FOUND", "Không tìm thấy đăng ký chờ hàng."));

        mockMvc.perform(patch("/api/v1/admin/restock-subscriptions/{id}/notify", 404L)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESTOCK_SUBSCRIPTION_NOT_FOUND"));
    }

    @Test
    void notifyVariant_asAdmin_returnsUpdatedRows() throws Exception {
        when(subscriptionService.notifyVariant(11L))
                .thenReturn(List.of(subscription(RestockStatus.NOTIFIED)));

        mockMvc.perform(post("/api/v1/admin/restock-subscriptions/notify-variant/{variantId}", 11L)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("NOTIFIED"));
        verify(subscriptionService).notifyVariant(11L);
    }

    @Test
    void notifyVariant_asStaff_returns403() throws Exception {
        mockMvc.perform(post("/api/v1/admin/restock-subscriptions/notify-variant/{variantId}", 11L)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(subscriptionService);
    }
}
