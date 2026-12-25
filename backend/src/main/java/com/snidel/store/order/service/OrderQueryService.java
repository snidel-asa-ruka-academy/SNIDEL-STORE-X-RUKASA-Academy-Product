package com.snidel.store.order.service;

import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.dto.request.GuestOrderLookupRequest;
import com.snidel.store.order.dto.response.AdminStatsOverviewResponse;
import com.snidel.store.order.dto.response.OrderDetailResponse;
import com.snidel.store.order.dto.response.OrderSummaryResponse;
import com.snidel.store.order.dto.response.TopSellingProductResponse;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.payment.api.PaymentApi;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.payment.dto.response.PaymentStatusResponse;
import com.snidel.store.shared.dto.PageResponse;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OrderQueryService {

    private static final int MAX_PAGE_SIZE = 50;

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderSupport orderSupport;
    private final IdentityApi identityApi;
    private final PaymentApi paymentApi;

    @Transactional(readOnly = true)
    public OrderDetailResponse lookupGuestOrder(GuestOrderLookupRequest request) {
        Order order = requireGuestOrder(request.orderCode(), request.contact());
        return orderSupport.buildOrderDetail(order);
    }

    public PaymentStatusResponse getGuestPaymentStatus(GuestOrderLookupRequest request) {
        Order order = requireGuestOrder(request.orderCode(), request.contact());
        return paymentApi.getGuestPaymentStatus(order.getOrderCode());
    }

    private Order requireGuestOrder(String orderCode, String rawContact) {
        String code = orderCode.trim();
        String contact = rawContact.trim();

        Order order = orderRepository.findByOrderCode(code)
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng khớp với thông tin tra cứu."));

        boolean matchesEmail = order.getGuestEmail() != null
                && order.getGuestEmail().equalsIgnoreCase(contact);
        boolean matchesPhone = order.getGuestPhone() != null
                && order.getGuestPhone().equals(contact);

        if (!matchesEmail && !matchesPhone) {
            throw new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng khớp với thông tin tra cứu.");
        }
        return order;
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderSummaryResponse> listMyOrders(String firebaseUid, OrderStatus status, int page, int size) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), MAX_PAGE_SIZE));
        Page<Order> orders = status != null
                ? orderRepository.findByUserIdAndStatusOrderByCreatedAtDesc(user.id(), status, pageable)
                : orderRepository.findByUserIdOrderByCreatedAtDesc(user.id(), pageable);
        return orderSupport.toOrderSummaryPage(orders);
    }

    @Transactional(readOnly = true)
    public OrderDetailResponse getMyOrderDetail(String firebaseUid, String orderCode) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        Order order = orderRepository.findByOrderCode(orderCode)
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));

        boolean privileged = "STAFF".equals(user.role()) || "ADMIN".equals(user.role());
        if (!privileged && (order.getUserId() == null || !order.getUserId().equals(user.id()))) {
            throw new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng.");
        }
        return orderSupport.buildOrderDetail(order);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderSummaryResponse> listAdminOrders(
            OrderStatus status,
            PaymentStatus paymentStatus,
            int page,
            int size
    ) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), MAX_PAGE_SIZE));
        Page<Order> orders = orderRepository.findAdminOrders(status, paymentStatus, pageable);
        return orderSupport.toOrderSummaryPage(orders);
    }

    @Transactional(readOnly = true)
    public AdminStatsOverviewResponse getStatsOverview(Instant from, Instant to) {
        BigDecimal totalRevenue = orderRepository.sumCompletedRevenue(from, to);
        long totalOrders = orderRepository.countOrdersInRange(from, to);
        long pendingOrders = orderRepository.countOrdersByStatusInRange(OrderStatus.PENDING, from, to);
        long completedOrders = orderRepository.countOrdersByStatusInRange(OrderStatus.COMPLETED, from, to);
        List<TopSellingProductResponse> topProducts = orderItemRepository.findTopSellingProducts(
                from, to, PageRequest.of(0, 5)
        );
        return new AdminStatsOverviewResponse(
                totalRevenue != null ? totalRevenue : BigDecimal.ZERO,
                totalOrders,
                pendingOrders,
                completedOrders,
                topProducts
        );
    }
}
