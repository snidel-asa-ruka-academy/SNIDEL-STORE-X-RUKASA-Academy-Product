package com.snidel.store.restock.controller;

import com.snidel.store.order.service.GuestOrderRateLimiter;
import com.snidel.store.restock.dto.request.RestockSubscriptionRequest;
import com.snidel.store.restock.dto.response.RestockSubscriptionResponse;
import com.snidel.store.restock.service.RestockSubscriptionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/restock-subscriptions")
@RequiredArgsConstructor
public class RestockSubscriptionController {

    private final RestockSubscriptionService subscriptionService;
    private final GuestOrderRateLimiter rateLimiter;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RestockSubscriptionResponse subscribe(
            @Valid @RequestBody RestockSubscriptionRequest request,
            HttpServletRequest httpRequest
    ) {
        rateLimiter.assertAllowed(clientIp(httpRequest));
        return subscriptionService.subscribe(request);
    }

    private static String clientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }
}
