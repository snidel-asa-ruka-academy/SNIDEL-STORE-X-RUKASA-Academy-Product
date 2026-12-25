package com.snidel.store.admin.controller;

import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.dto.request.UpdateProductImageRequest;
import com.snidel.store.catalog.dto.response.ProductImageResponse;
import com.snidel.store.catalog.dto.response.StockMovementResponse;
import com.snidel.store.catalog.domain.StockMovementReason;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.identity.controller.StaffAuthController;
import com.snidel.store.identity.domain.UserRole;
import com.snidel.store.identity.service.StaffLoginRateLimiter;
import com.snidel.store.identity.domain.UserStatus;
import com.snidel.store.identity.dto.response.StaffLoginResponse;
import com.snidel.store.identity.dto.response.UserProfileResponse;
import com.snidel.store.order.api.OrderApi;
import com.snidel.store.order.dto.response.AdminStatsOverviewResponse;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.dto.PageMeta;
import com.snidel.store.shared.dto.PageResponse;
import com.snidel.store.shared.exception.AccountLockedException;
import com.snidel.store.shared.exception.ForbiddenException;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.NotFoundException;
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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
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

@WebMvcTest(controllers = {
        AdminCatalogController.class,
        AdminOrderController.class,
        AdminUserController.class,
        AdminStatsController.class,
        StaffAuthController.class
})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-asa-ruka-store",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class AdminControllersTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private CatalogApi catalogApi;
    @MockitoBean private OrderApi orderApi;
    @MockitoBean private IdentityApi identityApi;
    @MockitoBean private StaffLoginRateLimiter staffLoginRateLimiter;
    @MockitoBean private JwtDecoder jwtDecoder;

    @Test
    void adminEndpoints_enforceRbacStrictly() throws Exception {
        // No token -> 401
        mockMvc.perform(get("/api/v1/admin/stats/overview"))
                .andExpect(status().isUnauthorized());

        // CUSTOMER -> 403
        mockMvc.perform(get("/api/v1/admin/stats/overview")
                        .with(jwt().jwt(j -> j.subject("uid-cust")).authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // STAFF -> 403 on /admin/users (ADMIN only)
        mockMvc.perform(get("/api/v1/admin/users")
                        .with(jwt().jwt(j -> j.subject("uid-staff")).authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isForbidden());

        verifyNoInteractions(orderApi, identityApi);
    }

    @Test
    void staffCanAccessStatsAndSoftDeleteProduct_adminCanListUsers() throws Exception {
        when(orderApi.getStatsOverview(any(), any())).thenReturn(
                new AdminStatsOverviewResponse(new BigDecimal("10000000"), 5, 1, 4, List.of())
        );
        when(identityApi.listUsers(eq(null), eq(null), eq(0), eq(20)))
                .thenReturn(new PageResponse<>(List.of(), new PageMeta(0, 20, 0L, 0, false)));

        mockMvc.perform(get("/api/v1/admin/stats/overview")
                        .with(jwt().jwt(j -> j.subject("uid-staff")).authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRevenue").value(10000000));

        mockMvc.perform(delete("/api/v1/admin/products/10")
                        .with(jwt().jwt(j -> j.subject("uid-staff")).authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isNoContent());
        verify(catalogApi).softDeleteProduct(10L);

        mockMvc.perform(get("/api/v1/admin/users")
                        .with(jwt().jwt(j -> j.subject("uid-admin")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.size").value(20));
    }

    @Test
    void adminCreatesStaffUser_returns201Created() throws Exception {
        when(identityApi.adminCreateUser(
                "uid-admin",
                "staff@example.com",
                "Nhân viên mới",
                "0909123456",
                "StaffPass@2026",
                UserRole.STAFF
        )).thenReturn(new UserProfileResponse(
                42L,
                "local:generated-uid",
                "staff@example.com",
                "Nhân viên mới",
                "0909123456",
                null,
                UserRole.STAFF,
                UserStatus.ACTIVE,
                Instant.parse("2026-01-01T00:00:00Z")
        ));

        mockMvc.perform(post("/api/v1/admin/users")
                        .with(jwt().jwt(j -> j.subject("uid-admin")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "staff@example.com",
                                  "fullName": "Nhân viên mới",
                                  "phone": "0909123456",
                                  "password": "StaffPass@2026",
                                  "role": "STAFF"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.firebaseUid").value("local:generated-uid"))
                .andExpect(jsonPath("$.email").value("staff@example.com"))
                .andExpect(jsonPath("$.role").value("STAFF"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void createUser_staffAndCustomerAreForbidden() throws Exception {
        String payload = """
                {
                  "email": "new@example.com",
                  "fullName": "Người dùng mới",
                  "password": "StaffPass@2026",
                  "role": "STAFF"
                }
                """;

        mockMvc.perform(post("/api/v1/admin/users")
                        .with(jwt().jwt(j -> j.subject("uid-staff")).authorities(new SimpleGrantedAuthority("ROLE_STAFF")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(post("/api/v1/admin/users")
                        .with(jwt().jwt(j -> j.subject("uid-customer")).authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        verifyNoInteractions(identityApi);
    }

    @Test
    void createUser_invalidPayload_returns400BadRequest() throws Exception {
        mockMvc.perform(post("/api/v1/admin/users")
                        .with(jwt().jwt(j -> j.subject("uid-admin")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "",
                                  "fullName": "Người dùng mới",
                                  "password": "StaffPass@2026",
                                  "role": "STAFF"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.field").value("email"));

        mockMvc.perform(post("/api/v1/admin/users")
                        .with(jwt().jwt(j -> j.subject("uid-admin")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "new@example.com",
                                  "fullName": "Người dùng mới",
                                  "password": "StaffPass@2026"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.field").value("role"));

        mockMvc.perform(post("/api/v1/admin/users")
                        .with(jwt().jwt(j -> j.subject("uid-admin")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "new@example.com",
                                  "fullName": "Người dùng mới",
                                  "password": "123",
                                  "role": "STAFF"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.field").value("password"));

        verifyNoInteractions(identityApi);
    }

    @Test
    void staffLogin_validCredentials_returns200WithoutBearerToken() throws Exception {
        UserProfileResponse profile = new UserProfileResponse(
                1L,
                "local:seed-admin-001",
                "admin@snidel.vn",
                "Quản trị viên SNIDEL",
                null,
                null,
                UserRole.ADMIN,
                UserStatus.ACTIVE,
                Instant.parse("2026-01-01T00:00:00Z")
        );
        when(identityApi.staffLogin("admin@snidel.vn", "SnidelAdmin@2026"))
                .thenReturn(new StaffLoginResponse(
                        "signed-staff-token",
                        Instant.parse("2026-12-17T07:00:00Z"),
                        profile
                ));

        mockMvc.perform(post("/api/v1/staff/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "admin@snidel.vn",
                                  "password": "SnidelAdmin@2026"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("signed-staff-token"))
                .andExpect(jsonPath("$.expiresAt").exists())
                .andExpect(jsonPath("$.user.role").value("ADMIN"))
                .andExpect(jsonPath("$.user.email").value("admin@snidel.vn"));
    }

    @Test
    void staffLogin_invalidCredentials_returns401() throws Exception {
        when(identityApi.staffLogin("admin@snidel.vn", "wrong-pass"))
                .thenThrow(new UnauthorizedException("INVALID_CREDENTIALS", "Email hoặc mật khẩu không chính xác."));

        mockMvc.perform(post("/api/v1/staff/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "admin@snidel.vn",
                                  "password": "wrong-pass"
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void staffLogin_customer_returns403StaffOnly() throws Exception {
        when(identityApi.staffLogin("customer@example.com", "Customer@2026"))
                .thenThrow(new ForbiddenException("STAFF_ONLY", "Chỉ nhân sự STAFF hoặc ADMIN được đăng nhập cổng quản trị."));

        mockMvc.perform(post("/api/v1/staff/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "customer@example.com",
                                  "password": "Customer@2026"
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("STAFF_ONLY"));
    }

    @Test
    void staffLogin_lockedAccount_returns423() throws Exception {
        when(identityApi.staffLogin("staff@snidel.vn", "SnidelStaff@2026"))
                .thenThrow(new AccountLockedException());

        mockMvc.perform(post("/api/v1/staff/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "staff@snidel.vn",
                                  "password": "SnidelStaff@2026"
                                }
                                """))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
    }

    @Test
    void staffLogin_blankPassword_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/staff/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "admin@snidel.vn",
                                  "password": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.field").value("password"));

        verifyNoInteractions(identityApi);
    }

    @Test
    void updateProductImage_primarySwitch_returnsUpdatedImage() throws Exception {
        when(catalogApi.updateProductImage(eq(10L), eq(20L), any(UpdateProductImageRequest.class)))
                .thenReturn(new ProductImageResponse(20L, "Beige", "https://cdn/1.jpg", "New alt", true, 5));

        mockMvc.perform(patch("/api/v1/admin/products/10/images/20")
                        .with(jwt().jwt(j -> j.subject("uid-staff")).authorities(new SimpleGrantedAuthority("ROLE_STAFF")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "isPrimary": true,
                                  "altText": "New alt"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(20))
                .andExpect(jsonPath("$.isPrimary").value(true))
                .andExpect(jsonPath("$.altText").value("New alt"));

        verify(catalogApi).updateProductImage(eq(10L), eq(20L), any(UpdateProductImageRequest.class));
    }

    @Test
    void deleteProductImage_existing_returns204() throws Exception {
        mockMvc.perform(delete("/api/v1/admin/products/10/images/20")
                        .with(jwt().jwt(j -> j.subject("uid-staff")).authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isNoContent());

        verify(catalogApi).deleteProductImage(10L, 20L);
    }

    @Test
    void deleteProductImage_notBelongingToProduct_returns404() throws Exception {
        doThrow(new NotFoundException("IMAGE_NOT_FOUND", "Không tìm thấy hình ảnh của sản phẩm."))
                .when(catalogApi).deleteProductImage(10L, 99L);

        mockMvc.perform(delete("/api/v1/admin/products/10/images/99")
                        .with(jwt().jwt(j -> j.subject("uid-staff")).authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("IMAGE_NOT_FOUND"));
    }

    @Test
    void listVariantStockMovements_returnsNewestMovements() throws Exception {
        when(catalogApi.listVariantStockMovements(10L)).thenReturn(List.of(
                new StockMovementResponse(
                        1L, 10L, 3, 5, 8, StockMovementReason.ADMIN_ADJUSTMENT,
                        null, "ADMIN", null, null, Instant.parse("2026-12-25T00:00:00Z")
                )
        ));

        mockMvc.perform(get("/api/v1/admin/variants/10/stock-movements")
                        .with(jwt().jwt(j -> j.subject("uid-staff")).authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].variantId").value(10))
                .andExpect(jsonPath("$[0].delta").value(3))
                .andExpect(jsonPath("$[0].reasonType").value("ADMIN_ADJUSTMENT"));

        verify(catalogApi).listVariantStockMovements(10L);
    }
}
