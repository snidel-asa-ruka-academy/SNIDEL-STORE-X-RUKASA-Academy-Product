package com.snidel.store.aftersales.controller;

import com.snidel.store.aftersales.dto.request.CreateReturnRequest;
import com.snidel.store.aftersales.dto.response.ReturnRequestResponse;
import com.snidel.store.aftersales.service.ReturnRequestService;
import com.snidel.store.order.service.GuestOrderRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class ReturnRequestController {

    private final ReturnRequestService returnRequestService;
    private final GuestOrderRateLimiter rateLimiter;

    @PostMapping("/api/v1/returns")
    @ResponseStatus(HttpStatus.CREATED)
    public ReturnRequestResponse createReturn(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateReturnRequest request,
            HttpServletRequest httpRequest
    ) {
        rateLimiter.assertAllowed(clientIp(httpRequest));
        return returnRequestService.createReturn(request, jwt != null ? jwt.getSubject() : null);
    }

    @GetMapping("/api/v1/orders/{orderCode}/returns")
    public List<ReturnRequestResponse> listReturnsForOrder(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String orderCode,
            @RequestParam(required = false) String contactEmail,
            @RequestParam(required = false) String contactPhone
    ) {
        return returnRequestService.listReturnsForOrder(
                orderCode,
                contactEmail,
                contactPhone,
                jwt != null ? jwt.getSubject() : null);
    }

    private static String clientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }
}
