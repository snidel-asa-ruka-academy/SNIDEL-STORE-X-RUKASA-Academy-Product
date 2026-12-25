package com.snidel.store.voucher.controller;

import com.snidel.store.voucher.dto.request.VoucherPreviewRequest;
import com.snidel.store.voucher.dto.response.ActiveVoucherResponse;
import com.snidel.store.voucher.dto.response.VoucherPreviewResponse;
import com.snidel.store.voucher.service.VoucherPreviewRateLimiter;
import com.snidel.store.voucher.service.VoucherService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/v1/vouchers")
@RequiredArgsConstructor
public class VoucherController {

    private final VoucherService voucherService;
    private final ObjectProvider<VoucherPreviewRateLimiter> rateLimiterProvider;

    @GetMapping("/active")
    public List<ActiveVoucherResponse> listActive(
            @RequestParam(required = false) BigDecimal subtotal
    ) {
        return voucherService.listActive(subtotal);
    }

    @PostMapping("/preview")
    public VoucherPreviewResponse preview(
            @Valid @RequestBody VoucherPreviewRequest request,
            HttpServletRequest httpRequest
    ) {
        VoucherPreviewRateLimiter rateLimiter = rateLimiterProvider.getIfAvailable();
        if (rateLimiter != null) {
            rateLimiter.checkAllowed(resolveCallerKey(httpRequest));
        }
        return voucherService.preview(request);
    }

    private static String resolveCallerKey(HttpServletRequest httpRequest) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getName() != null
                && !"anonymousUser".equals(auth.getName())) {
            return "user:" + auth.getName();
        }
        if (httpRequest == null) {
            return "ip:unknown";
        }
        String forwarded = httpRequest.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return "ip:" + forwarded.split(",")[0].trim();
        }
        return "ip:" + (httpRequest.getRemoteAddr() == null ? "unknown" : httpRequest.getRemoteAddr());
    }
}
