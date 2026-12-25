package com.snidel.store.order.service;

import com.snidel.store.catalog.domain.StockMovementReason;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.order.domain.ActorType;
import com.snidel.store.order.domain.OrderStateMachine;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.domain.ShipmentStatus;
import com.snidel.store.order.dto.request.CancelOrderRequest;
import com.snidel.store.order.dto.request.GuestCancelOrderRequest;
import com.snidel.store.order.dto.request.GuestOrderLookupRequest;
import com.snidel.store.order.dto.request.TransitionOrderStatusRequest;
import com.snidel.store.order.dto.request.UpdateShippingAddressRequest;
import com.snidel.store.order.dto.response.OrderDetailResponse;
import com.snidel.store.order.entity.Order;
import com.snidel.store.notification.channel.NotificationChannelFactory;
import com.snidel.store.notification.domain.NotificationType;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.order.repository.ShipmentRepository;
import com.snidel.store.payment.api.PaymentApi;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.payment.domain.PaymentTransactionStatus;
import com.snidel.store.shared.event.OrderStatusChangedEvent;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.voucher.api.VoucherApi;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static com.snidel.store.shared.util.Texts.normalizeBlankToNull;

@Service
public class OrderLifecycleService {

    private final OrderRepository orderRepository;
    private final ShipmentRepository shipmentRepository;
    private final OrderSupport orderSupport;
    private final OrderStateMachine stateMachine;
    private final IdentityApi identityApi;
    private final PaymentApi paymentApi;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;
    private final NotificationChannelFactory notificationChannelFactory;
    private final VoucherApi voucherApi;

    @Autowired
    public OrderLifecycleService(
            OrderRepository orderRepository,
            ShipmentRepository shipmentRepository,
            OrderSupport orderSupport,
            OrderStateMachine stateMachine,
            IdentityApi identityApi,
            PaymentApi paymentApi,
            ApplicationEventPublisher eventPublisher,
            Clock clock,
            NotificationChannelFactory notificationChannelFactory,
            ObjectProvider<VoucherApi> voucherApiProvider
    ) {
        this.orderRepository = orderRepository;
        this.shipmentRepository = shipmentRepository;
        this.orderSupport = orderSupport;
        this.stateMachine = stateMachine;
        this.identityApi = identityApi;
        this.paymentApi = paymentApi;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.notificationChannelFactory = notificationChannelFactory;
        this.voucherApi = voucherApiProvider != null ? voucherApiProvider.getIfAvailable() : null;
    }

    public OrderLifecycleService(
            OrderRepository orderRepository,
            ShipmentRepository shipmentRepository,
            OrderSupport orderSupport,
            OrderStateMachine stateMachine,
            IdentityApi identityApi,
            PaymentApi paymentApi,
            ApplicationEventPublisher eventPublisher,
            Clock clock,
            NotificationChannelFactory notificationChannelFactory
    ) {
        this(orderRepository, shipmentRepository, orderSupport, stateMachine, identityApi,
                paymentApi, eventPublisher, clock, notificationChannelFactory, null);
    }

    public OrderLifecycleService(
            OrderRepository orderRepository,
            ShipmentRepository shipmentRepository,
            OrderSupport orderSupport,
            OrderStateMachine stateMachine,
            IdentityApi identityApi,
            PaymentApi paymentApi,
            ApplicationEventPublisher eventPublisher,
            Clock clock
    ) {
        this(orderRepository, shipmentRepository, orderSupport, stateMachine, identityApi,
                paymentApi, eventPublisher, clock, null, null);
    }

    private void releaseOrderVoucherIfPresent(Order order) {
        if (voucherApi != null && order.getVoucherCode() != null && !order.getVoucherCode().isBlank()) {
            voucherApi.releaseVoucherUsage(order.getVoucherCode(), order.getId());
        }
    }

    @Transactional
    public OrderDetailResponse cancelMyOrder(String firebaseUid, String orderCode, CancelOrderRequest request) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        Order order = orderRepository.findByOrderCodeForUpdate(orderCode)
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));

        if (order.getUserId() == null || !order.getUserId().equals(user.id())) {
            throw new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng.");
        }

        assertGiftShadowOrderMutable(order);

        OrderStatus previous = order.getStatus();
        stateMachine.validateTransition(previous, OrderStatus.CANCELLED, false);

        String reason = request != null ? normalizeBlankToNull(request.reason()) : null;
        order.setStatus(OrderStatus.CANCELLED);
        order.setCancelReason(reason != null ? reason : "Khách hàng yêu cầu hủy đơn.");
        order.setCancelledBy(ActorType.CUSTOMER);
        orderRepository.save(order);

        orderSupport.restockOrderItems(
                order.getId(), StockMovementReason.ORDER_CANCELLED, order.getOrderCode(), "CUSTOMER", user.id(), order.getCancelReason());
        releaseOrderVoucherIfPresent(order);
        paymentApi.markOrderPaymentsTerminal(order.getId(), PaymentTransactionStatus.CANCELLED);
        orderSupport.recordHistory(order.getId(), previous, OrderStatus.CANCELLED, ActorType.CUSTOMER, user.id(), order.getCancelReason());

        eventPublisher.publishEvent(new OrderStatusChangedEvent(
                order.getId(),
                order.getOrderCode(),
                order.getUserId(),
                user.email(),
                previous.name(),
                OrderStatus.CANCELLED.name(),
                order.getCancelReason()
        ));

        return orderSupport.buildOrderDetail(order);
    }

    @Transactional
    public OrderDetailResponse cancelGuestOrder(GuestCancelOrderRequest request) {
        Order order = requireGuestOrderForUpdate(request.orderCode(), request.contact());

        OrderStatus previous = order.getStatus();
        stateMachine.validateTransition(previous, OrderStatus.CANCELLED, false);

        String reason = normalizeBlankToNull(request.reason());
        order.setStatus(OrderStatus.CANCELLED);
        order.setCancelReason(reason != null ? reason : "Khách hàng yêu cầu hủy đơn.");
        order.setCancelledBy(ActorType.CUSTOMER);
        orderRepository.save(order);

        orderSupport.restockOrderItems(
                order.getId(), StockMovementReason.ORDER_CANCELLED, order.getOrderCode(), "CUSTOMER", null, order.getCancelReason());
        releaseOrderVoucherIfPresent(order);
        paymentApi.markOrderPaymentsTerminal(order.getId(), PaymentTransactionStatus.CANCELLED);
        orderSupport.recordHistory(order.getId(), previous, OrderStatus.CANCELLED, ActorType.CUSTOMER, null, order.getCancelReason());

        eventPublisher.publishEvent(new OrderStatusChangedEvent(
                order.getId(),
                order.getOrderCode(),
                order.getUserId(),
                order.getGuestEmail(),
                previous.name(),
                OrderStatus.CANCELLED.name(),
                order.getCancelReason()
        ));

        return orderSupport.buildOrderDetail(order);
    }

    @Transactional
    public PaymentSessionResponse retryGuestPayment(GuestOrderLookupRequest request) {
        Order order = requireGuestOrderForUpdate(request.orderCode(), request.contact());

        if (order.getPaymentMethod() != PaymentMethod.SEPAY) {
            throw new ConflictException("PAYMENT_RETRY_NOT_ALLOWED", "Chỉ hỗ trợ tạo lại phiên thanh toán cho đơn SePay.");
        }
        if (order.getStatus() != OrderStatus.PENDING || order.getPaymentStatus() != PaymentStatus.UNPAID) {
            throw new ConflictException("PAYMENT_RETRY_NOT_ALLOWED", "Đơn hàng không còn ở trạng thái chờ thanh toán.");
        }
        if (order.getPaymentExpiresAt() == null || !Instant.now(clock).isBefore(order.getPaymentExpiresAt())) {
            throw new ConflictException("PAYMENT_SESSION_EXPIRED", "Phiên thanh toán của đơn hàng đã hết hạn.");
        }

        return paymentApi.retrySePayPayment(order.getId(), order.getOrderCode(), resolvePayableAmount(order));
    }

    private Order requireGuestOrderForUpdate(String orderCode, String rawContact) {
        String code = orderCode.trim();
        String contact = rawContact.trim();

        Order order = orderRepository.findByOrderCodeForUpdate(code)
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

    @Transactional
    public OrderDetailResponse updateShippingAddress(
            String orderCode,
            String firebaseUid,
            UpdateShippingAddressRequest request
    ) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        Order order = orderRepository.findByOrderCodeForUpdate(orderCode)
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));

        if (order.getUserId() == null || !order.getUserId().equals(user.id())) {
            throw new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng.");
        }

        assertGiftShadowOrderMutable(order);

        OrderStatus current = order.getStatus();
        if (current != OrderStatus.PENDING && current != OrderStatus.CONFIRMED) {
            throw new ConflictException("ORDER_ALREADY_DISPATCHED", "Đơn hàng đã được giao đi, không thể cập nhật địa chỉ.");
        }
        if (shipmentRepository.existsByOrderIdAndStatus(order.getId(), ShipmentStatus.IN_TRANSIT)
                || shipmentRepository.existsByOrderIdAndStatus(order.getId(), ShipmentStatus.DELIVERED)) {
            throw new ConflictException("ORDER_ALREADY_DISPATCHED", "Đơn hàng đã được giao đi, không thể cập nhật địa chỉ.");
        }

        order.setRecipientName(request.recipientName());
        order.setRecipientPhone(request.recipientPhone());
        order.setShippingAddressSnapshot(request.shippingAddress());
        if (request.note() != null) {
            order.setNote(normalizeBlankToNull(request.note()));
        }
        orderRepository.save(order);

        orderSupport.recordHistory(
                order.getId(),
                current,
                current,
                ActorType.CUSTOMER,
                user.id(),
                "Khách cập nhật địa chỉ/thông tin nhận hàng"
        );

        return orderSupport.buildOrderDetail(order);
    }

    @Transactional
    public PaymentSessionResponse retryPayment(String firebaseUid, String orderCode) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        Order order = orderRepository.findByOrderCodeForUpdate(orderCode)
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));

        if (order.getUserId() == null || !order.getUserId().equals(user.id())) {
            throw new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng.");
        }
        if (order.getPaymentMethod() != PaymentMethod.SEPAY) {
            throw new ConflictException("PAYMENT_RETRY_NOT_ALLOWED", "Chỉ hỗ trợ tạo lại phiên thanh toán cho đơn SePay.");
        }
        if (order.getStatus() != OrderStatus.PENDING || order.getPaymentStatus() != PaymentStatus.UNPAID) {
            throw new ConflictException("PAYMENT_RETRY_NOT_ALLOWED", "Đơn hàng không còn ở trạng thái chờ thanh toán.");
        }
        if (order.getPaymentExpiresAt() == null || !Instant.now(clock).isBefore(order.getPaymentExpiresAt())) {
            throw new ConflictException("PAYMENT_SESSION_EXPIRED", "Phiên thanh toán của đơn hàng đã hết hạn.");
        }

        return paymentApi.retrySePayPayment(order.getId(), order.getOrderCode(), resolvePayableAmount(order));
    }

    @Transactional
    public PaymentSessionResponse requestPreorderBalance(String actorFirebaseUid, String orderCode) {
        if (actorFirebaseUid != null && !actorFirebaseUid.isBlank()) {
            identityApi.requireActiveUser(actorFirebaseUid);
        }
        Order order = orderRepository.findByOrderCodeForUpdate(orderCode)
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));
        if (!"PREORDER".equals(order.getOrderType())) {
            throw new ConflictException(
                    "NOT_PREORDER_ORDER",
                    "Đơn hàng không phải là đơn đặt trước."
            );
        }
        if (order.getPaymentStatus() != PaymentStatus.PARTIALLY_PAID) {
            throw new ConflictException(
                    "PREORDER_BALANCE_NOT_DUE",
                    "Đơn đặt trước chưa thanh toán tiền cọc hoặc đã thanh toán đủ."
            );
        }
        if (order.getRemainingAmount() == null || order.getRemainingAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ConflictException(
                    "PREORDER_BALANCE_NOT_DUE",
                    "Đơn đặt trước không còn số tiền cần thanh toán."
            );
        }

        PaymentSessionResponse session = paymentApi.initiateBalancePayment(
                order.getId(), order.getOrderCode(), order.getRemainingAmount());
        Instant dueAt = Instant.now(clock).plus(48, ChronoUnit.HOURS);
        order.setBalanceDueAt(dueAt);
        orderRepository.save(order);

        if (notificationChannelFactory != null) {
            notificationChannelFactory.dispatchAll(
                    order.getUserId(),
                    order.getGuestEmail(),
                    NotificationType.PREORDER_BALANCE_DUE,
                    "Thanh toán phần còn lại đơn hàng " + order.getOrderCode(),
                    "Vui lòng thanh toán " + order.getRemainingAmount().toPlainString()
                            + " VND tiền còn lại của đơn đặt trước trước hạn thanh toán.",
                    order.getOrderCode()
            );
        }
        return session;
    }

    private static BigDecimal resolvePayableAmount(Order order) {
        if ("PREORDER".equals(order.getOrderType())
                && order.getDepositAmount() != null
                && order.getDepositAmount().compareTo(BigDecimal.ZERO) > 0) {
            return order.getDepositAmount();
        }
        return order.getTotalAmount();
    }

    private static void assertGiftShadowOrderMutable(Order order) {
        if ("GIFT".equals(order.getOrderType())
                && order.getStatus() == OrderStatus.PENDING
                && order.getPaymentStatus() == PaymentStatus.PAID) {
            throw new ConflictException(
                    "GIFT_ORDER_LOCKED",
                    "Đơn quà tặng đã thanh toán không thể hủy hoặc sửa địa chỉ trực tiếp."
            );
        }
    }

    @Transactional
    public void expireOrderById(Long orderId, String reason) {
        Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null || order.getStatus() != OrderStatus.PENDING) {
            return;
        }
        if (order.getPaymentMethod() == PaymentMethod.SEPAY && order.getPaymentStatus() != PaymentStatus.UNPAID) {
            return;
        }

        OrderStatus previous = order.getStatus();
        order.setStatus(OrderStatus.CANCELLED);
        order.setCancelReason(reason);
        order.setCancelledBy(ActorType.SYSTEM);
        orderRepository.save(order);

        orderSupport.restockOrderItems(
                order.getId(), StockMovementReason.ORDER_CANCELLED, order.getOrderCode(), "SYSTEM", null, reason);
        releaseOrderVoucherIfPresent(order);
        paymentApi.markOrderPaymentsTerminal(order.getId(), PaymentTransactionStatus.EXPIRED);
        orderSupport.recordHistory(order.getId(), previous, OrderStatus.CANCELLED, ActorType.SYSTEM, null, reason);

        eventPublisher.publishEvent(new OrderStatusChangedEvent(
                order.getId(),
                order.getOrderCode(),
                order.getUserId(),
                order.getGuestEmail(),
                previous.name(),
                OrderStatus.CANCELLED.name(),
                reason
        ));
    }

    @Transactional
    public OrderDetailResponse transitionOrderStatus(
            String actorFirebaseUid,
            String orderCode,
            TransitionOrderStatusRequest request
    ) {
        AuthenticatedUser actor = identityApi.requireActiveUser(actorFirebaseUid);
        ActorType actorType = "ADMIN".equals(actor.role()) ? ActorType.ADMIN : ActorType.STAFF;

        Order order = orderRepository.findByOrderCodeForUpdate(orderCode)
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));

        OrderStatus previous = order.getStatus();
        OrderStatus target = request.targetStatus();
        boolean hasReturnedShipment = target == OrderStatus.DELIVERY_FAILED
                && shipmentRepository.existsByOrderIdAndStatus(order.getId(), ShipmentStatus.RETURNED);

        stateMachine.validateTransition(previous, target, hasReturnedShipment);

        String reason = normalizeBlankToNull(request.reason());
        order.setStatus(target);
        if (target == OrderStatus.CANCELLED || target == OrderStatus.REJECTED) {
            order.setCancelReason(reason);
            order.setCancelledBy(actorType);
            releaseOrderVoucherIfPresent(order);
            paymentApi.markOrderPaymentsTerminal(order.getId(), PaymentTransactionStatus.CANCELLED);
        }
        if (target == OrderStatus.COMPLETED
                && order.getPaymentMethod() == PaymentMethod.COD
                && order.getPaymentStatus() == PaymentStatus.UNPAID) {
            Instant now = Instant.now(clock);
            order.setPaymentStatus(PaymentStatus.PAID);
            paymentApi.markCodPaymentSucceeded(order.getId(), now);
        }
        orderRepository.save(order);

        if (stateMachine.shouldRestockOnTransition(target, request.restock())) {
            orderSupport.restockOrderItems(
                    order.getId(),
                    target == OrderStatus.DELIVERY_FAILED
                            ? StockMovementReason.ORDER_RETURNED
                            : StockMovementReason.ORDER_CANCELLED,
                    order.getOrderCode(),
                    actorType.name(),
                    actor.id(),
                    reason
            );
        }

        orderSupport.recordHistory(order.getId(), previous, target, actorType, actor.id(), reason);

        eventPublisher.publishEvent(new OrderStatusChangedEvent(
                order.getId(),
                order.getOrderCode(),
                order.getUserId(),
                order.getGuestEmail(),
                previous.name(),
                target.name(),
                reason
        ));

        return orderSupport.buildOrderDetail(order);
    }
}
