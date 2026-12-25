package com.snidel.store.identity.controller;

import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.identity.dto.request.StaffChangePasswordRequest;
import com.snidel.store.identity.dto.request.StaffLoginRequest;
import com.snidel.store.identity.dto.response.StaffLoginResponse;
import com.snidel.store.identity.service.StaffLoginRateLimiter;
import com.snidel.store.identity.service.TotpService;
import com.snidel.store.shared.exception.UnauthorizedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

@RestController
@RequestMapping("/api/v1/staff/auth")
@RequiredArgsConstructor
public class StaffAuthController {

    private final IdentityApi identityApi;
    private final StaffLoginRateLimiter rateLimiter;
    private final ObjectProvider<JdbcClient> jdbcClientProvider;
    private final ObjectProvider<TotpService> totpServiceProvider;

    @PostMapping("/login")
    public StaffLoginResponse login(@Valid @RequestBody StaffLoginRequest request, HttpServletRequest httpRequest) {
        String clientIp = httpRequest.getRemoteAddr();
        String email = request.email();
        rateLimiter.assertNotRateLimited(clientIp, email);
        try {
            StaffLoginResponse response = identityApi.staffLogin(email, request.password());
            assertMfaIfEnabled(email, request.totpCode());
            rateLimiter.reset(clientIp, email);
            return response;
        } catch (UnauthorizedException ex) {
            rateLimiter.recordFailure(clientIp, email);
            throw ex;
        }
    }

    private void assertMfaIfEnabled(String email, String totpCode) {
        JdbcClient jdbc = jdbcClientProvider.getIfAvailable();
        TotpService totpService = totpServiceProvider.getIfAvailable();
        if (jdbc == null || totpService == null || email == null) {
            return;
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        MfaRow row = jdbc.sql("SELECT mfa_enabled, mfa_secret_enc FROM users WHERE email = :email")
                .param("email", normalizedEmail)
                .query((rs, i) -> new MfaRow(rs.getBoolean("mfa_enabled"), rs.getString("mfa_secret_enc")))
                .optional()
                .orElse(null);
        if (row == null || !row.enabled() || row.secretEnc() == null || row.secretEnc().isBlank()) {
            return;
        }
        if (totpCode == null || totpCode.isBlank()) {
            throw new UnauthorizedException("MFA_REQUIRED", "Tài khoản yêu cầu mã xác thực 2 lớp (6 số).");
        }
        String secret = totpService.decryptSecret(row.secretEnc());
        if (!totpService.verifyCode(secret, totpCode)) {
            throw new UnauthorizedException("INVALID_MFA_CODE", "Mã xác thực 2 lớp không đúng hoặc đã hết hạn.");
        }
    }

    private record MfaRow(boolean enabled, String secretEnc) {}

    @PostMapping("/change-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody StaffChangePasswordRequest request
    ) {
        identityApi.changeStaffPassword(jwt.getSubject(), request.currentPassword(), request.newPassword());
    }
}
