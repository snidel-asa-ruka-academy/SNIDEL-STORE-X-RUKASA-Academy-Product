package com.snidel.store.identity.controller;

import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.identity.service.StaffLoginRateLimiter;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.TooManyRequestsException;
import com.snidel.store.shared.exception.UnauthorizedException;
import com.snidel.store.shared.security.LockedAccountFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = StaffAuthController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, LockedAccountFilter.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-asa-ruka-store",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class StaffAuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IdentityApi identityApi;

    @MockitoBean
    private StaffLoginRateLimiter rateLimiter;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static final String LOGIN_PAYLOAD = """
            {
              "email": "admin@snidel.vn",
              "password": "WrongPass@2026"
            }
            """;

    @Test
    void login_rateLimited_returns429WithRetryAfterHeader() throws Exception {
        doThrow(new TooManyRequestsException(900)).when(rateLimiter).assertNotRateLimited(eq("127.0.0.1"), eq("admin@snidel.vn"));

        mockMvc.perform(post("/api/v1/staff/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(LOGIN_PAYLOAD))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "900"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(jsonPath("$.status").value(429));

        verify(identityApi, never()).staffLogin(eq("admin@snidel.vn"), eq("WrongPass@2026"));
    }

    @Test
    void login_invalidCredentials_recordsFailure() throws Exception {
        when(identityApi.staffLogin("admin@snidel.vn", "WrongPass@2026"))
                .thenThrow(new UnauthorizedException("INVALID_CREDENTIALS", "Email hoặc mật khẩu không chính xác."));

        mockMvc.perform(post("/api/v1/staff/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(LOGIN_PAYLOAD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        verify(rateLimiter).recordFailure(eq("127.0.0.1"), eq("admin@snidel.vn"));
        verify(rateLimiter, never()).reset(eq("127.0.0.1"), eq("admin@snidel.vn"));
    }

    @Test
    void changePassword_staff_returns204() throws Exception {
        mockMvc.perform(post("/api/v1/staff/auth/change-password")
                        .with(jwt().jwt(j -> j.subject("local:seed-staff-001"))
                                .authorities(new SimpleGrantedAuthority("ROLE_STAFF")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "currentPassword": "OldPass@2026",
                                  "newPassword": "NewPass@2026"
                                }
                                """))
                .andExpect(status().isNoContent());

        verify(identityApi).changeStaffPassword("local:seed-staff-001", "OldPass@2026", "NewPass@2026");
    }

    @Test
    void changePassword_wrongCurrent_returns400InvalidCurrentPassword() throws Exception {
        doThrow(new BadRequestException("INVALID_CURRENT_PASSWORD", "Mật khẩu hiện tại không chính xác.", "currentPassword"))
                .when(identityApi).changeStaffPassword("local:seed-staff-001", "WrongPass", "NewPass@2026");

        mockMvc.perform(post("/api/v1/staff/auth/change-password")
                        .with(jwt().jwt(j -> j.subject("local:seed-staff-001"))
                                .authorities(new SimpleGrantedAuthority("ROLE_STAFF")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "currentPassword": "WrongPass",
                                  "newPassword": "NewPass@2026"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CURRENT_PASSWORD"))
                .andExpect(jsonPath("$.field").value("currentPassword"));
    }

    @Test
    void changePassword_samePassword_returns400PasswordUnchanged() throws Exception {
        doThrow(new BadRequestException("PASSWORD_UNCHANGED", "Mật khẩu mới không được trùng với mật khẩu hiện tại.", "newPassword"))
                .when(identityApi).changeStaffPassword("local:seed-staff-001", "OldPass@2026", "OldPass@2026");

        mockMvc.perform(post("/api/v1/staff/auth/change-password")
                        .with(jwt().jwt(j -> j.subject("local:seed-staff-001"))
                                .authorities(new SimpleGrantedAuthority("ROLE_STAFF")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "currentPassword": "OldPass@2026",
                                  "newPassword": "OldPass@2026"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_UNCHANGED"))
                .andExpect(jsonPath("$.field").value("newPassword"));
    }

    @Test
    void changePassword_customer_returns403() throws Exception {
        mockMvc.perform(post("/api/v1/staff/auth/change-password")
                        .with(jwt().jwt(j -> j.subject("uid-customer"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "currentPassword": "OldPass@2026",
                                  "newPassword": "NewPass@2026"
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        verify(identityApi, never()).changeStaffPassword(eq("uid-customer"), eq("OldPass@2026"), eq("NewPass@2026"));
    }

    @Test
    void changePassword_shortNewPassword_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/staff/auth/change-password")
                        .with(jwt().jwt(j -> j.subject("local:seed-staff-001"))
                                .authorities(new SimpleGrantedAuthority("ROLE_STAFF")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "currentPassword": "OldPass@2026",
                                  "newPassword": "short"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.field").value("newPassword"));

        verifyNoInteractions(identityApi);
    }
}
