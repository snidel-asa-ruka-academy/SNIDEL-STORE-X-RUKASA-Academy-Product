package com.snidel.store.order.api;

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

import java.time.Instant;

public interface OrderApi {

    PageResponse<OrderSummaryResponse> listAdminOrders(OrderStatus status, PaymentStatus paymentStatus, int page, int size);

    OrderDetailResponse transitionOrderStatus(String actorFirebaseUid, String orderCode, TransitionOrderStatusRequest request);

    ShipmentResponse createShipment(String actorFirebaseUid, String orderCode, UpsertShipmentRequest request);

    ShipmentResponse updateShipment(String actorFirebaseUid, Long shipmentId, UpdateShipmentRequest request);

    RefundResponse refundOrder(String actorFirebaseUid, String orderCode, RefundOrderRequest request);

    AdminStatsOverviewResponse getStatsOverview(Instant from, Instant to);

    PaymentSessionResponse requestPreorderBalance(String actorFirebaseUid, String orderCode);
}
