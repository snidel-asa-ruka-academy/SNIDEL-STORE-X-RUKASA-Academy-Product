package com.snidel.store.order.controller;

import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.domain.ShippingMethod;
import com.snidel.store.order.dto.request.CancelOrderRequest;
import com.snidel.store.order.dto.request.GuestCancelOrderRequest;
import com.snidel.store.order.dto.request.GuestOrderLookupRequest;
import com.snidel.store.order.dto.request.PlaceGuestOrderRequest;
import com.snidel.store.order.dto.request.PlaceOrderRequest;
import com.snidel.store.order.dto.request.UpdateShippingAddressRequest;
import com.snidel.store.order.dto.response.OrderDetailResponse;
import com.snidel.store.order.dto.response.OrderSummaryResponse;
import com.snidel.store.order.dto.response.PlaceOrderResponse;
import com.snidel.store.order.dto.response.ShippingQuoteResponse;
import com.snidel.store.order.service.GuestOrderRateLimiter;
import com.snidel.store.order.service.ShippingFeeCalculator;
import com.snidel.store.order.service.OrderLifecycleService;
import com.snidel.store.order.service.OrderPlacementService;
import com.snidel.store.order.service.OrderQueryService;
import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.dto.response.PaymentStatusResponse;
import com.snidel.store.shared.dto.PageResponse;
import com.snidel.store.shared.exception.BadRequestException;

import java.math.BigDecimal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderPlacementService orderPlacementService;
    private final OrderQueryService orderQueryService;
    private final OrderLifecycleService orderLifecycleService;
    private final GuestOrderRateLimiter guestOrderRateLimiter;
    private final ShippingFeeCalculator shippingFeeCalculator;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PlaceOrderResponse placeOrder(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody PlaceOrderRequest request
    ) {
        return orderPlacementService.placeOrder(jwt.getSubject(), request, idempotencyKey);
    }

    @GetMapping
    public PageResponse<OrderSummaryResponse> listMyOrders(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        return orderQueryService.listMyOrders(jwt.getSubject(), status, page, size);
    }

    @PostMapping("/guest")
    @ResponseStatus(HttpStatus.CREATED)
    public PlaceOrderResponse placeGuestOrder(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody PlaceGuestOrderRequest request,
            HttpServletRequest httpRequest
    ) {
        guestOrderRateLimiter.assertAllowed(clientIp(httpRequest));
        return orderPlacementService.placeGuestOrder(request, idempotencyKey);
    }

    @PostMapping("/guest/lookup")
    public OrderDetailResponse lookupGuestOrder(
            @Valid @RequestBody GuestOrderLookupRequest request,
            HttpServletRequest httpRequest
    ) {
        guestOrderRateLimiter.assertAllowed(clientIp(httpRequest));
        return orderQueryService.lookupGuestOrder(request);
    }

    @PostMapping("/guest/payment-status")
    public PaymentStatusResponse getGuestPaymentStatus(
            @Valid @RequestBody GuestOrderLookupRequest request,
            HttpServletRequest httpRequest
    ) {
        guestOrderRateLimiter.assertAllowed(clientIp(httpRequest));
        return orderQueryService.getGuestPaymentStatus(request);
    }

    @PostMapping("/guest/cancel")
    public OrderDetailResponse cancelGuestOrder(
            @Valid @RequestBody GuestCancelOrderRequest request,
            HttpServletRequest httpRequest
    ) {
        guestOrderRateLimiter.assertAllowed(clientIp(httpRequest));
        return orderLifecycleService.cancelGuestOrder(request);
    }

    @PostMapping("/guest/payment/retry")
    public PaymentSessionResponse retryGuestPayment(
            @Valid @RequestBody GuestOrderLookupRequest request,
            HttpServletRequest httpRequest
    ) {
        guestOrderRateLimiter.assertAllowed(clientIp(httpRequest));
        return orderLifecycleService.retryGuestPayment(request);
    }

    @GetMapping("/{orderCode}")
    public OrderDetailResponse getMyOrderDetail(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String orderCode
    ) {
        return orderQueryService.getMyOrderDetail(jwt.getSubject(), orderCode);
    }

    @PostMapping("/{orderCode}/cancel")
    public OrderDetailResponse cancelMyOrder(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String orderCode,
            @RequestBody(required = false) @Valid CancelOrderRequest request
    ) {
        return orderLifecycleService.cancelMyOrder(jwt.getSubject(), orderCode, request);
    }

    @PatchMapping("/{orderCode}/shipping-address")
    public OrderDetailResponse updateShippingAddress(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String orderCode,
            @Valid @RequestBody UpdateShippingAddressRequest request
    ) {
        return orderLifecycleService.updateShippingAddress(orderCode, jwt.getSubject(), request);
    }

    @PostMapping("/{orderCode}/payment/retry")
    public PaymentSessionResponse retryPayment(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String orderCode
    ) {
        return orderLifecycleService.retryPayment(jwt.getSubject(), orderCode);
    }

    @GetMapping("/shipping-quote")
    public ShippingQuoteResponse shippingQuote(
            @RequestParam BigDecimal subtotal,
            @RequestParam(required = false) String province,
            @RequestParam(required = false, defaultValue = "STANDARD") String method
    ) {
        if (subtotal.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("INVALID_SUBTOTAL", "Giá trị đơn hàng không được âm.", "subtotal");
        }
        return shippingFeeCalculator.quote(subtotal, province, ShippingMethod.fromNullable(method));
    }

    private static String clientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }
}
