package com.snidel.store.identity.controller;

import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.identity.dto.request.StaffChangePasswordRequest;
import com.snidel.store.identity.dto.request.StaffLoginRequest;
import com.snidel.store.identity.dto.response.StaffLoginResponse;
import com.snidel.store.identity.service.StaffLoginRateLimiter;
import com.snidel.store.shared.exception.UnauthorizedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/staff/auth")
@RequiredArgsConstructor
public class StaffAuthController {

    private final IdentityApi identityApi;
    private final StaffLoginRateLimiter rateLimiter;

    @PostMapping("/login")
    public StaffLoginResponse login(@Valid @RequestBody StaffLoginRequest request, HttpServletRequest httpRequest) {
        String clientIp = httpRequest.getRemoteAddr();
        String email = request.email();
        rateLimiter.assertNotRateLimited(clientIp, email);
        try {
            StaffLoginResponse response = identityApi.staffLogin(email, request.password());
            rateLimiter.reset(clientIp, email);
            return response;
        } catch (UnauthorizedException ex) {
            rateLimiter.recordFailure(clientIp, email);
            throw ex;
        }
    }

    @PostMapping("/change-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody StaffChangePasswordRequest request
    ) {
        identityApi.changeStaffPassword(jwt.getSubject(), request.currentPassword(), request.newPassword());
    }
}
