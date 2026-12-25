package com.snidel.store.voucher.controller;

import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.voucher.domain.DiscountType;
import com.snidel.store.voucher.dto.response.ActiveVoucherResponse;
import com.snidel.store.voucher.dto.response.VoucherPreviewResponse;
import com.snidel.store.voucher.dto.response.VoucherResponse;
import com.snidel.store.voucher.service.VoucherService;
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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {VoucherController.class, AdminVoucherController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class VoucherControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private VoucherService voucherService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static ActiveVoucherResponse activeVoucher() {
        return new ActiveVoucherResponse(
                1L, "WELCOME10", "Giảm 10% tối đa 300.000₫", null, DiscountType.PERCENT,
                new BigDecimal("10"), new BigDecimal("300000"), BigDecimal.ZERO,
                1, true, null, null, true, new BigDecimal("300000"), BigDecimal.ZERO);
    }

    private static VoucherResponse adminVoucher() {
        return new VoucherResponse(
                1L, "WELCOME10", "Giảm 10% tối đa 300.000₫", null, DiscountType.PERCENT,
                new BigDecimal("10"), new BigDecimal("300000"), BigDecimal.ZERO,
                null, 1, true, 0, null, null, null, true,
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-01T00:00:00Z"));
    }

    @Test
    void activeVouchers_publicEndpoint_withoutToken_returns200() throws Exception {
        when(voucherService.listActive(any())).thenReturn(List.of(activeVoucher()));

        mockMvc.perform(get("/api/v1/vouchers/active").param("subtotal", "1500000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("WELCOME10"))
                .andExpect(jsonPath("$[0].eligible").value(true))
                .andExpect(jsonPath("$[0].estimatedDiscount").value(300000));
    }

    @Test
    void previewVoucher_publicEndpoint_withoutToken_returns200() throws Exception {
        when(voucherService.preview(any())).thenReturn(new VoucherPreviewResponse(
                true, "SNIDEL200", "Giảm 200.000₫", DiscountType.FIXED,
                new BigDecimal("200000"), BigDecimal.ZERO, null,
                new BigDecimal("2000000"), BigDecimal.ZERO));

        mockMvc.perform(post("/api/v1/vouchers/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"SNIDEL200\",\"subtotal\":2500000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.discountAmount").value(200000));
    }

    @Test
    void adminListVouchers_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/admin/vouchers"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(voucherService);
    }

    @Test
    void adminListVouchers_asStaff_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/vouchers")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(voucherService);
    }

    @Test
    void adminListVouchers_asAdmin_returns200() throws Exception {
        when(voucherService.listAdmin()).thenReturn(List.of(adminVoucher()));

        mockMvc.perform(get("/api/v1/admin/vouchers")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("WELCOME10"))
                .andExpect(jsonPath("$[0].active").value(true));
    }

    @Test
    void adminCreateVoucher_asAdmin_returns201() throws Exception {
        when(voucherService.create(any())).thenReturn(adminVoucher());

        mockMvc.perform(post("/api/v1/admin/vouchers")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "WELCOME10",
                                  "title": "Giảm 10% tối đa 300.000₫",
                                  "discountType": "PERCENT",
                                  "discountValue": 10,
                                  "maxDiscount": 300000,
                                  "minOrderAmount": 0,
                                  "active": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("WELCOME10"));
    }
}
