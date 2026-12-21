package com.snidel.store.identity.controller;

import com.snidel.store.identity.domain.UserRole;
import com.snidel.store.identity.domain.UserStatus;
import com.snidel.store.identity.dto.response.AddressResponse;
import com.snidel.store.identity.dto.response.UserProfileResponse;
import com.snidel.store.identity.service.IdentityService;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.AccountLockedException;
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

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AuthSyncController.class, ProfileController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-asa-ruka-store",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class IdentityControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IdentityService identityService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    private UserProfileResponse sampleProfile() {
        return new UserProfileResponse(
                1L,
                "uid-1",
                "pharita@example.com",
                "Pharita",
                "0912345678",
                null,
                UserRole.CUSTOMER,
                UserStatus.ACTIVE,
                Instant.parse("2026-12-13T07:00:00Z")
        );
    }

    @Test
    void authSync_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/auth/sync"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(identityService);
    }

    @Test
    void authSync_withValidJwt_returns200() throws Exception {
        when(identityService.syncUser(any(), any())).thenReturn(sampleProfile());

        mockMvc.perform(post("/api/v1/auth/sync")
                        .with(jwt().jwt(j -> j.subject("uid-1").claim("email", "pharita@example.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firebaseUid").value("uid-1"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
    }

    @Test
    void authSync_lockedUser_returns423() throws Exception {
        when(identityService.syncUser(any(), any())).thenThrow(new AccountLockedException());

        mockMvc.perform(post("/api/v1/auth/sync")
                        .with(jwt().jwt(j -> j.subject("uid-locked"))))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
    }

    @Test
    void updateProfile_blankFullName_returns400WithField() throws Exception {
        mockMvc.perform(patch("/api/v1/me")
                        .with(jwt().jwt(j -> j.subject("uid-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.field").value("fullName"));

        verify(identityService, never()).updateMyProfile(eq("uid-1"), any());
    }

    @Test
    void addresses_crudFlow_respectsValidationOwnershipAndNullDistrict() throws Exception {
        AddressResponse addr = new AddressResponse(
                5L, "Pharita", "0912345678", "TP. Hồ Chí Minh", null, "Bến Nghé", "12 Nguyễn Huệ", true
        );
        when(identityService.listMyAddresses("uid-1")).thenReturn(List.of(addr));
        when(identityService.createMyAddress(eq("uid-1"), any())).thenReturn(addr);
        doThrow(new NotFoundException("ADDRESS_NOT_FOUND", "Không tìm thấy địa chỉ giao hàng."))
                .when(identityService).deleteMyAddress("uid-1", 999L);

        mockMvc.perform(get("/api/v1/me/addresses").with(jwt().jwt(j -> j.subject("uid-1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].district").isEmpty())
                .andExpect(jsonPath("$[0].isDefault").value(true));

        mockMvc.perform(post("/api/v1/me/addresses")
                        .with(jwt().jwt(j -> j.subject("uid-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "recipientName": "Pharita",
                                  "phone": "0912345678",
                                  "province": "TP. Hồ Chí Minh",
                                  "district": null,
                                  "ward": "Bến Nghé",
                                  "streetLine": "12 Nguyễn Huệ",
                                  "isDefault": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(5));

        mockMvc.perform(delete("/api/v1/me/addresses/999").with(jwt().jwt(j -> j.subject("uid-1"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ADDRESS_NOT_FOUND"));

        mockMvc.perform(delete("/api/v1/me/addresses/5").with(jwt().jwt(j -> j.subject("uid-1"))))
                .andExpect(status().isNoContent());

        verify(identityService).deleteMyAddress("uid-1", 5L);
    }
}
