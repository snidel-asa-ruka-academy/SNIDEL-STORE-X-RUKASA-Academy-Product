package com.snidel.store.gift.controller;

import com.snidel.store.gift.dto.response.AdminGiftSummaryResponse;
import com.snidel.store.gift.service.GiftService;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminGiftController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class AdminGiftControllerTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant CLAIMED_AT = Instant.parse("2026-12-02T09:30:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GiftService giftService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static AdminGiftSummaryResponse summary() {
        return new AdminGiftSummaryResponse(
                100L,
                "gift_0123456789abcdef",
                GiftService.STATUS_CLAIMED,
                "Nguyen An",
                "ao-tweed",
                "Áo tweed",
                "Tran Binh",
                "Kem",
                "M",
                CREATED_AT,
                CLAIMED_AT
        );
    }

    @Test
    void listGifts_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/admin/gifts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(giftService);
    }

    @Test
    void listGifts_asStaff_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/gifts")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(giftService);
    }

    @Test
    void listGifts_asAdmin_returns200WithExpectedFields() throws Exception {
        when(giftService.listAdminGifts("CLAIMED")).thenReturn(List.of(summary()));

        mockMvc.perform(get("/api/v1/admin/gifts")
                        .param("status", "CLAIMED")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(100))
                .andExpect(jsonPath("$[0].giftToken").value("gift_0123456789abcdef"))
                .andExpect(jsonPath("$[0].status").value("CLAIMED"))
                .andExpect(jsonPath("$[0].senderName").value("Nguyen An"))
                .andExpect(jsonPath("$[0].productSlug").value("ao-tweed"))
                .andExpect(jsonPath("$[0].productTitle").value("Áo tweed"))
                .andExpect(jsonPath("$[0].recipientName").value("Tran Binh"))
                .andExpect(jsonPath("$[0].selectedColor").value("Kem"))
                .andExpect(jsonPath("$[0].selectedSize").value("M"))
                .andExpect(jsonPath("$[0].createdAt").value("2026-12-01T10:00:00Z"))
                .andExpect(jsonPath("$[0].claimedAt").value("2026-12-02T09:30:00Z"));

        verify(giftService).listAdminGifts("CLAIMED");
    }
}
