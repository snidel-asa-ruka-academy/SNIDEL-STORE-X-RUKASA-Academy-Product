package com.snidel.store.order.service;

import com.snidel.store.order.api.OrderApi;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.dto.request.RefundOrderRequest;
import com.snidel.store.order.dto.request.TransitionOrderStatusRequest;
import com.snidel.store.order.dto.request.UpdateShipmentRequest;
import com.snidel.store.order.dto.request.UpsertShipmentRequest;
import com.snidel.store.order.dto.response.AdminStatsOverviewResponse;
import com.snidel.store.order.dto.response.OrderDetailResponse;
import com.snidel.store.order.dto.response.OrderSummaryResponse;
import com.snidel.store.order.dto.response.RefundResponse;
import com.snidel.store.order.dto.response.ShipmentResponse;
import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.shared.dto.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class OrderApiFacade implements OrderApi {

    private final OrderQueryService orderQueryService;
    private final OrderLifecycleService orderLifecycleService;
    private final OrderFulfillmentService orderFulfillmentService;

    @Override
    public PageResponse<OrderSummaryResponse> listAdminOrders(
            OrderStatus status,
            PaymentStatus paymentStatus,
            int page,
            int size
    ) {
        return orderQueryService.listAdminOrders(status, paymentStatus, page, size);
    }

    @Override
    public OrderDetailResponse transitionOrderStatus(
            String actorFirebaseUid,
            String orderCode,
            TransitionOrderStatusRequest request
    ) {
        return orderLifecycleService.transitionOrderStatus(actorFirebaseUid, orderCode, request);
    }

    @Override
    public ShipmentResponse createShipment(
            String actorFirebaseUid,
            String orderCode,
            UpsertShipmentRequest request
    ) {
        return orderFulfillmentService.createShipment(actorFirebaseUid, orderCode, request);
    }

    @Override
    public ShipmentResponse updateShipment(
            String actorFirebaseUid,
            Long shipmentId,
            UpdateShipmentRequest request
    ) {
        return orderFulfillmentService.updateShipment(actorFirebaseUid, shipmentId, request);
    }

    @Override
    public RefundResponse refundOrder(
            String actorFirebaseUid,
            String orderCode,
            RefundOrderRequest request
    ) {
        return orderFulfillmentService.refundOrder(actorFirebaseUid, orderCode, request);
    }

    @Override
    public AdminStatsOverviewResponse getStatsOverview(Instant from, Instant to) {
        return orderQueryService.getStatsOverview(from, to);
    }

    @Override
    public PaymentSessionResponse requestPreorderBalance(String actorFirebaseUid, String orderCode) {
        return orderLifecycleService.requestPreorderBalance(actorFirebaseUid, orderCode);
    }
}
