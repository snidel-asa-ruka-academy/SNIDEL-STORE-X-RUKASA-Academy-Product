package com.snidel.store.lookbook.controller;

import com.snidel.store.lookbook.dto.response.AdminLookbookResponse;
import com.snidel.store.lookbook.service.UserLookbookService;
import com.snidel.store.shared.config.SecurityConfig;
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

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminLookbookController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class AdminLookbookControllerTest {

    private static final String SHARE_SLUG = "my-select-abc123";
    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserLookbookService lookbookService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static AdminLookbookResponse response(boolean isPublic) {
        return new AdminLookbookResponse(
                50L,
                SHARE_SLUG,
                "My Select",
                "1023",
                "Nguyen An",
                "an@example.com",
                3L,
                5,
                2L,
                isPublic,
                CREATED_AT
        );
    }

    @Test
    void list_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/admin/lookbooks"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(lookbookService);
    }

    @Test
    void list_withCustomerToken_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/lookbooks")
                        .with(jwt().jwt(j -> j.subject("uid-customer"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        verifyNoInteractions(lookbookService);
    }

    @Test
    void list_withStaffToken_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/lookbooks")
                        .with(jwt().jwt(j -> j.subject("uid-staff"))
                                .authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(lookbookService);
    }

    @Test
    void list_withAdminToken_returns200() throws Exception {
        when(lookbookService.listAdminLookbooks()).thenReturn(List.of(response(true)));

        mockMvc.perform(get("/api/v1/admin/lookbooks")
                        .with(jwt().jwt(j -> j.subject("uid-admin"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(50))
                .andExpect(jsonPath("$[0].shareSlug").value(SHARE_SLUG))
                .andExpect(jsonPath("$[0].creatorEmail").value("an@example.com"))
                .andExpect(jsonPath("$[0].itemCount").value(3))
                .andExpect(jsonPath("$[0].referralCount").value(2))
                .andExpect(jsonPath("$[0].isPublic").value(true));
    }

    @Test
    void updateVisibility_withAdminToken_returns200() throws Exception {
        when(lookbookService.updateLookbookVisibility(eq(50L), anyBoolean())).thenReturn(response(false));

        mockMvc.perform(patch("/api/v1/admin/lookbooks/{id}/visibility", 50L)
                        .with(jwt().jwt(j -> j.subject("uid-admin"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"isPublic":false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPublic").value(false));
        verify(lookbookService).updateLookbookVisibility(50L, false);
    }

    @Test
    void updateVisibility_withStaffToken_returns403() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/lookbooks/{id}/visibility", 50L)
                        .with(jwt().jwt(j -> j.subject("uid-staff"))
                                .authorities(new SimpleGrantedAuthority("ROLE_STAFF")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"isPublic":false}
                                """))
                .andExpect(status().isForbidden());
        verifyNoInteractions(lookbookService);
    }

    @Test
    void updateVisibility_missing_returns404() throws Exception {
        when(lookbookService.updateLookbookVisibility(eq(999L), anyBoolean()))
                .thenThrow(new NotFoundException("LOOKBOOK_NOT_FOUND", "Không tìm thấy lookbook."));

        mockMvc.perform(patch("/api/v1/admin/lookbooks/{id}/visibility", 999L)
                        .with(jwt().jwt(j -> j.subject("uid-admin"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"isPublic":true}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LOOKBOOK_NOT_FOUND"));
    }

    @Test
    void delete_withAdminToken_returns204() throws Exception {
        mockMvc.perform(delete("/api/v1/admin/lookbooks/{id}", 50L)
                        .with(jwt().jwt(j -> j.subject("uid-admin"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isNoContent());
        verify(lookbookService).adminDelete(50L);
    }

    @Test
    void delete_missing_returns404() throws Exception {
        doThrow(new NotFoundException("LOOKBOOK_NOT_FOUND", "Không tìm thấy lookbook."))
                .when(lookbookService).adminDelete(999L);

        mockMvc.perform(delete("/api/v1/admin/lookbooks/{id}", 999L)
                        .with(jwt().jwt(j -> j.subject("uid-admin"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LOOKBOOK_NOT_FOUND"));
    }
}
