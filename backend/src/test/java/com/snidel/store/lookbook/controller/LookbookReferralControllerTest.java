package com.snidel.store.lookbook.controller;

import com.snidel.store.lookbook.dto.response.LookbookReferralResponse;
import com.snidel.store.lookbook.service.LookbookReferralService;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.NotFoundException;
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

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = LookbookReferralController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class LookbookReferralControllerTest {

    private static final String SHARE_SLUG = "my-select-abc123";
    private static final String ORDER_CODE = "ORD-2026-0001";
    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LookbookReferralService referralService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static LookbookReferralResponse response() {
        return new LookbookReferralResponse(1L, SHARE_SLUG, ORDER_CODE, "RECORDED", null, CREATED_AT);
    }

    @Test
    void record_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/lookbooks/referrals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"shareSlug":"my-select-abc123","orderCode":"ORD-2026-0001"}
                                """))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(referralService);
    }

    @Test
    void record_withToken_returns201() throws Exception {
        when(referralService.record(eq("fire-uid-1"), any())).thenReturn(response());

        mockMvc.perform(post("/api/v1/lookbooks/referrals")
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"shareSlug":"my-select-abc123","orderCode":"ORD-2026-0001"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.shareSlug").value(SHARE_SLUG))
                .andExpect(jsonPath("$.orderCode").value(ORDER_CODE))
                .andExpect(jsonPath("$.status").value("RECORDED"));
    }

    @Test
    void record_invalidBody_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/lookbooks/referrals")
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"shareSlug":"","orderCode":""}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(referralService);
    }

    @Test
    void record_selfReferral_returns400WithCode() throws Exception {
        when(referralService.record(eq("fire-uid-1"), any()))
                .thenThrow(new BadRequestException("SELF_REFERRAL", "Không thể tự giới thiệu.", "orderCode"));

        mockMvc.perform(post("/api/v1/lookbooks/referrals")
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"shareSlug":"my-select-abc123","orderCode":"ORD-2026-0001"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SELF_REFERRAL"));
    }

    @Test
    void record_missingLookbook_returns404() throws Exception {
        when(referralService.record(eq("fire-uid-1"), any()))
                .thenThrow(new NotFoundException("LOOKBOOK_NOT_FOUND", "Không tìm thấy lookbook."));

        mockMvc.perform(post("/api/v1/lookbooks/referrals")
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"shareSlug":"missing","orderCode":"ORD-2026-0001"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LOOKBOOK_NOT_FOUND"));
    }

    @Test
    void listMine_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/lookbooks/referrals/me"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(referralService);
    }

    @Test
    void listMine_withToken_returns200() throws Exception {
        when(referralService.getMine("fire-uid-1")).thenReturn(List.of(response()));

        mockMvc.perform(get("/api/v1/lookbooks/referrals/me")
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].shareSlug").value(SHARE_SLUG))
                .andExpect(jsonPath("$[0].orderCode").value(ORDER_CODE));
    }
}
