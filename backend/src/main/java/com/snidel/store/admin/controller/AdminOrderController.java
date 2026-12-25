package com.snidel.store.admin.controller;

import com.snidel.store.order.api.OrderApi;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.dto.request.RefundOrderRequest;
import com.snidel.store.order.dto.request.TransitionOrderStatusRequest;
import com.snidel.store.order.dto.request.UpdateShipmentRequest;
import com.snidel.store.order.dto.request.UpsertShipmentRequest;
import com.snidel.store.order.dto.response.OrderDetailResponse;
import com.snidel.store.order.dto.response.OrderSummaryResponse;
import com.snidel.store.order.dto.response.RefundResponse;
import com.snidel.store.order.dto.response.ShipmentResponse;
import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.shared.dto.PageResponse;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminOrderController {

    private final OrderApi orderApi;

    @GetMapping("/orders")
    public PageResponse<OrderSummaryResponse> listAdminOrders(
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) PaymentStatus paymentStatus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return orderApi.listAdminOrders(status, paymentStatus, page, size);
    }

    @PatchMapping("/orders/{orderCode}/status")
    public OrderDetailResponse transitionOrderStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String orderCode,
            @Valid @RequestBody TransitionOrderStatusRequest request
    ) {
        return orderApi.transitionOrderStatus(jwt.getSubject(), orderCode, request);
    }

    @PostMapping("/orders/{orderCode}/shipments")
    @ResponseStatus(HttpStatus.CREATED)
    public ShipmentResponse createShipment(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String orderCode,
            @Valid @RequestBody UpsertShipmentRequest request
    ) {
        return orderApi.createShipment(jwt.getSubject(), orderCode, request);
    }

    @PatchMapping("/shipments/{shipmentId}")
    public ShipmentResponse updateShipment(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shipmentId,
            @Valid @RequestBody UpdateShipmentRequest request
    ) {
        return orderApi.updateShipment(jwt.getSubject(), shipmentId, request);
    }

    @PostMapping("/orders/{orderCode}/refund")
    @ResponseStatus(HttpStatus.CREATED)
    public RefundResponse refundOrder(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String orderCode,
            @Valid @RequestBody RefundOrderRequest request
    ) {
        return orderApi.refundOrder(jwt.getSubject(), orderCode, request);
    }

    @PostMapping("/orders/{orderCode}/preorder/request-balance")
    public PaymentSessionResponse requestPreorderBalance(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String orderCode
    ) {
        return orderApi.requestPreorderBalance(jwt.getSubject(), orderCode);
    }
}
