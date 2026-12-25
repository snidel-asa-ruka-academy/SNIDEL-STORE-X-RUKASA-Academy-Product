package com.snidel.store.identity.controller;

import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.identity.service.TotpService;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Opt-in TOTP MFA management for back-office staff/admin accounts.
 * Existing accounts stay untouched (mfa_enabled = 0) until explicitly enabled.
 */
@RestController
@RequestMapping("/api/v1/staff/auth/mfa")
@PreAuthorize("hasAnyRole('STAFF', 'CSKH', 'MERCHANDISER', 'ADMIN')")
@RequiredArgsConstructor
public class StaffMfaController {

    private final JdbcClient jdbcClient;
    private final IdentityApi identityApi;
    private final TotpService totpService;

    @GetMapping("/status")
    public Map<String, Object> status(@AuthenticationPrincipal Jwt jwt) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        boolean enabled = Boolean.TRUE.equals(jdbcClient.sql("SELECT mfa_enabled FROM users WHERE id = :id")
                .param("id", user.id())
                .query(Boolean.class)
                .optional()
                .orElse(false));
        return Map.of("mfaEnabled", enabled);
    }

    @PostMapping("/setup")
    @Transactional
    public Map<String, Object> setup(@AuthenticationPrincipal Jwt jwt) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        boolean enabled = Boolean.TRUE.equals(jdbcClient.sql("SELECT mfa_enabled FROM users WHERE id = :id")
                .param("id", user.id())
                .query(Boolean.class)
                .optional()
                .orElse(false));
        if (enabled) {
            throw new ConflictException("MFA_ALREADY_ENABLED", "Xác thực 2 lớp đã được bật. Hãy tắt trước khi thiết lập lại.");
        }
        String secret = totpService.generateBase32Secret();
        String enc = totpService.encryptSecret(secret);
        jdbcClient.sql("UPDATE users SET mfa_secret_enc = :enc, mfa_enabled = 0 WHERE id = :id")
                .param("enc", enc)
                .param("id", user.id())
                .update();
        return Map.of(
                "secret", secret,
                "otpauthUri", totpService.buildOtpAuthUri(user.email(), secret)
        );
    }

    @PostMapping("/enable")
    @Transactional
    public Map<String, Object> enable(@AuthenticationPrincipal Jwt jwt, @RequestBody Map<String, String> body) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        String code = body == null ? null : body.get("totpCode");
        String enc = jdbcClient.sql("SELECT mfa_secret_enc FROM users WHERE id = :id")
                .param("id", user.id())
                .query(String.class)
                .optional()
                .orElse(null);
        if (enc == null || enc.isBlank()) {
            throw new BadRequestException("MFA_NOT_INITIALIZED", "Vui lòng gọi thiết lập MFA trước.", "totpCode");
        }
        String plain = totpService.decryptSecret(enc);
        if (!totpService.verifyCode(plain, code)) {
            throw new BadRequestException("INVALID_MFA_CODE", "Mã xác thực 6 số không đúng hoặc đã hết hạn.", "totpCode");
        }
        jdbcClient.sql("UPDATE users SET mfa_enabled = 1 WHERE id = :id")
                .param("id", user.id())
                .update();
        return Map.of("mfaEnabled", true);
    }

    @PostMapping("/disable")
    @Transactional
    public Map<String, Object> disable(@AuthenticationPrincipal Jwt jwt, @RequestBody Map<String, String> body) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        String code = body == null ? null : body.get("totpCode");
        String enc = jdbcClient.sql("SELECT mfa_secret_enc FROM users WHERE id = :id AND mfa_enabled = 1")
                .param("id", user.id())
                .query(String.class)
                .optional()
                .orElse(null);
        if (enc == null || enc.isBlank()) {
            return Map.of("mfaEnabled", false);
        }
        String plain = totpService.decryptSecret(enc);
        if (!totpService.verifyCode(plain, code)) {
            throw new BadRequestException("INVALID_MFA_CODE", "Mã xác thực 6 số không đúng hoặc đã hết hạn.", "totpCode");
        }
        jdbcClient.sql("UPDATE users SET mfa_enabled = 0, mfa_secret_enc = NULL WHERE id = :id")
                .param("id", user.id())
                .update();
        return Map.of("mfaEnabled", false);
    }
}
