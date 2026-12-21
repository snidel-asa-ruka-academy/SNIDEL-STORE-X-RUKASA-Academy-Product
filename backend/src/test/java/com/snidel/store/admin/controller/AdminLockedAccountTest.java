package com.snidel.store.admin.controller;

import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.identity.service.StaffLoginRateLimiter;
import com.snidel.store.order.api.OrderApi;
import com.snidel.store.order.dto.response.AdminStatsOverviewResponse;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.dto.PageMeta;
import com.snidel.store.shared.dto.PageResponse;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.security.LockedAccountFilter;
import com.snidel.store.shared.security.UserAuthSnapshot;
import com.snidel.store.shared.security.UserAuthorityProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        AdminCatalogController.class,
        AdminStatsController.class,
        AdminUserController.class
})
@Import({SecurityConfig.class, GlobalExceptionHandler.class, LockedAccountFilter.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-asa-ruka-store",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class AdminLockedAccountTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private UserAuthorityProvider userAuthorityProvider;

    @MockitoBean
    private StaffLoginRateLimiter staffLoginRateLimiter;

    @MockitoBean
    private CatalogApi catalogApi;

    @MockitoBean
    private OrderApi orderApi;

    @MockitoBean
    private IdentityApi identityApi;

    @Test
    void lockedStaffUser_blockedOnAdminCategoriesWith423() throws Exception {
        when(userAuthorityProvider.findByFirebaseUid("uid-locked-staff"))
                .thenReturn(Optional.of(new UserAuthSnapshot(9L, "STAFF", true)));

        mockMvc.perform(get("/api/v1/admin/categories")
                        .with(jwt().jwt(j -> j.subject("uid-locked-staff"))
                                .authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"))
                .andExpect(jsonPath("$.status").value(423));

        verifyNoInteractions(catalogApi);
    }

    @Test
    void lockedStaffUser_blockedOnAdminStatsWith423() throws Exception {
        when(userAuthorityProvider.findByFirebaseUid("uid-locked-staff"))
                .thenReturn(Optional.of(new UserAuthSnapshot(9L, "STAFF", true)));

        mockMvc.perform(get("/api/v1/admin/stats/overview")
                        .with(jwt().jwt(j -> j.subject("uid-locked-staff"))
                                .authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));

        verifyNoInteractions(orderApi);
    }

    @Test
    void lockedAdminUser_blockedOnAdminUsersWith423() throws Exception {
        when(userAuthorityProvider.findByFirebaseUid("uid-locked-admin"))
                .thenReturn(Optional.of(new UserAuthSnapshot(1L, "ADMIN", true)));

        mockMvc.perform(get("/api/v1/admin/users")
                        .with(jwt().jwt(j -> j.subject("uid-locked-admin"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));

        verifyNoInteractions(identityApi);
    }

    @Test
    void activeStaffUser_isNotBlockedByLockedFilter() throws Exception {
        when(userAuthorityProvider.findByFirebaseUid(anyString()))
                .thenReturn(Optional.of(new UserAuthSnapshot(9L, "STAFF", false)));
        when(catalogApi.listAdminCategories()).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/admin/categories")
                        .with(jwt().jwt(j -> j.subject("uid-active-staff"))
                                .authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isOk());

        verify(userAuthorityProvider).findByFirebaseUid("uid-active-staff");
    }

    @Test
    void unknownUser_notBlockedByLockedFilter_whenProviderReturnsEmpty() throws Exception {
        when(userAuthorityProvider.findByFirebaseUid(anyString()))
                .thenReturn(Optional.empty());
        when(orderApi.getStatsOverview(any(), any()))
                .thenReturn(new AdminStatsOverviewResponse(BigDecimal.ZERO, 0, 0, 0, List.of()));
        when(identityApi.listUsers(eq(null), eq(null), eq(0), eq(20)))
                .thenReturn(new PageResponse<>(List.of(), new PageMeta(0, 20, 0L, 0, false)));

        mockMvc.perform(get("/api/v1/admin/stats/overview")
                        .with(jwt().jwt(j -> j.subject("uid-unknown"))
                                .authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/admin/users")
                        .with(jwt().jwt(j -> j.subject("uid-unknown"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk());

        verify(userAuthorityProvider, times(2)).findByFirebaseUid("uid-unknown");
    }
}
