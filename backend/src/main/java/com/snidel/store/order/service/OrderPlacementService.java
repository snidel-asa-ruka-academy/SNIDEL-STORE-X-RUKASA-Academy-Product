package com.snidel.store.order.service;

import com.snidel.store.cart.api.CartApi;
import com.snidel.store.cart.api.CartCheckoutItem;
import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.api.VariantSnapshot;
import com.snidel.store.identity.api.AddressSnapshot;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.loyalty.api.LoyaltyApi;
import com.snidel.store.catalog.domain.StockMovementReason;
import com.snidel.store.catalog.entity.ProductVariant;
import com.snidel.store.inventory.service.InventoryReservationService;
import com.snidel.store.order.domain.ActorType;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.domain.ShippingMethod;
import com.snidel.store.order.dto.request.GuestOrderItemInput;
import com.snidel.store.order.dto.request.PlaceGuestOrderRequest;
import com.snidel.store.order.dto.request.PlaceOrderRequest;
import com.snidel.store.order.dto.response.PlaceOrderResponse;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.OrderItem;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.payment.api.PaymentApi;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.shared.config.SePayProperties;
import com.snidel.store.shared.event.OrderPlacedEvent;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.voucher.api.AppliedVoucher;
import com.snidel.store.voucher.api.VoucherApi;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.snidel.store.shared.util.Texts.normalizeBlankToNull;

@Slf4j
@Service
public class OrderPlacementService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] ORDER_CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ".toCharArray();
    private static final int ORDER_CODE_SUFFIX_LENGTH = 8;

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderSupport orderSupport;
    private final IdentityApi identityApi;
    private final CatalogApi catalogApi;
    private final CartApi cartApi;
    private final PaymentApi paymentApi;
    private final SePayProperties sePayProperties;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final VoucherApi voucherApi;
    private final ShippingFeeCalculator shippingFeeCalculator;
    private final InventoryReservationService inventoryReservationService;
    private final LoyaltyApi loyaltyApi;

    @Autowired
    public OrderPlacementService(
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            OrderSupport orderSupport,
            IdentityApi identityApi,
            CatalogApi catalogApi,
            CartApi cartApi,
            PaymentApi paymentApi,
            SePayProperties sePayProperties,
            ApplicationEventPublisher eventPublisher,
            TransactionTemplate transactionTemplate,
            Clock clock,
            VoucherApi voucherApi,
            ShippingFeeCalculator shippingFeeCalculator,
            InventoryReservationService inventoryReservationService,
            LoyaltyApi loyaltyApi
    ) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.orderSupport = orderSupport;
        this.identityApi = identityApi;
        this.catalogApi = catalogApi;
        this.cartApi = cartApi;
        this.paymentApi = paymentApi;
        this.sePayProperties = sePayProperties;
        this.eventPublisher = eventPublisher;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.voucherApi = voucherApi;
        this.shippingFeeCalculator = shippingFeeCalculator;
        this.inventoryReservationService = inventoryReservationService;
        this.loyaltyApi = loyaltyApi;
    }

    public OrderPlacementService(
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            OrderSupport orderSupport,
            IdentityApi identityApi,
            CatalogApi catalogApi,
            CartApi cartApi,
            PaymentApi paymentApi,
            SePayProperties sePayProperties,
            ApplicationEventPublisher eventPublisher,
            TransactionTemplate transactionTemplate,
            Clock clock,
            VoucherApi voucherApi,
            ShippingFeeCalculator shippingFeeCalculator,
            InventoryReservationService inventoryReservationService
    ) {
        this(orderRepository, orderItemRepository, orderSupport, identityApi, catalogApi, cartApi,
                paymentApi, sePayProperties, eventPublisher, transactionTemplate, clock, voucherApi,
                shippingFeeCalculator, inventoryReservationService, null);
    }

    public OrderPlacementService(
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            OrderSupport orderSupport,
            IdentityApi identityApi,
            CatalogApi catalogApi,
            CartApi cartApi,
            PaymentApi paymentApi,
            SePayProperties sePayProperties,
            ApplicationEventPublisher eventPublisher,
            TransactionTemplate transactionTemplate,
            Clock clock,
            VoucherApi voucherApi,
            ShippingFeeCalculator shippingFeeCalculator
    ) {
        this(orderRepository, orderItemRepository, orderSupport, identityApi, catalogApi, cartApi,
                paymentApi, sePayProperties, eventPublisher, transactionTemplate, clock, voucherApi,
                shippingFeeCalculator, null);
    }

    /**
     * Legacy constructor kept for unit tests that do not exercise voucher redemption.
     */
    OrderPlacementService(
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            OrderSupport orderSupport,
            IdentityApi identityApi,
            CatalogApi catalogApi,
            CartApi cartApi,
            PaymentApi paymentApi,
            SePayProperties sePayProperties,
            ApplicationEventPublisher eventPublisher,
            TransactionTemplate transactionTemplate,
            Clock clock
    ) {
        this(orderRepository, orderItemRepository, orderSupport, identityApi, catalogApi, cartApi,
                paymentApi, sePayProperties, eventPublisher, transactionTemplate, clock, null,
                new ShippingFeeCalculator(), null);
    }

    public PlaceOrderResponse placeOrder(String firebaseUid, PlaceOrderRequest request, String idempotencyKey) {
        String normalizedIdem = normalizeBlankToNull(idempotencyKey);
        try {
            return transactionTemplate.execute(status ->
                    placeOrderInTransaction(firebaseUid, request, normalizedIdem));
        } catch (DataIntegrityViolationException ex) {
            Long userId = identityApi.requireActiveUser(firebaseUid).id();
            PlaceOrderResponse replay = replayExistingOrder(
                    normalizedIdem, request.paymentMethod(), userId, null);
            if (replay != null) {
                log.info("Idempotent replay after concurrent order insert for idempotencyKey={}", normalizedIdem);
                return replay;
            }
            throw ex;
        }
    }

    private PlaceOrderResponse placeOrderInTransaction(
            String firebaseUid,
            PlaceOrderRequest request,
            String normalizedIdem
    ) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);

        PlaceOrderResponse existingReplay = replayExistingOrder(
                normalizedIdem, request.paymentMethod(), user.id(), null);
        if (existingReplay != null) {
            return existingReplay;
        }

        List<CartCheckoutItem> cartItems = cartApi.getCartItemsForCheckout(user.id());
        if (cartItems.isEmpty()) {
            throw new BadRequestException("EMPTY_CART", "Giỏ hàng của bạn đang trống.", "items");
        }

        ShippingInfo shipping = resolveShippingInfo(user.id(), request);
        ShippingMethod shippingMethod = ShippingMethod.fromNullable(request.shippingMethod());
        List<LineInput> lines = cartItems.stream()
                .map(ci -> new LineInput(ci.variantId(), ci.quantity()))
                .toList();

        PlaceOrderResponse response = createOrderInternal(
                user.id(),
                null,
                null,
                user.email(),
                shipping,
                request.paymentMethod(),
                normalizeBlankToNull(request.note()),
                normalizeBlankToNull(request.voucherCode()),
                normalizedIdem,
                lines,
                shippingMethod,
                normalizeBlankToNull(request.reservationToken()),
                Boolean.TRUE.equals(request.useStoreCredit())
        );

        cartApi.clearCartByUserId(user.id());
        return response;
    }

    public PlaceOrderResponse placeGuestOrder(PlaceGuestOrderRequest request, String idempotencyKey) {
        String normalizedEmail = request.guestEmail().trim().toLowerCase(Locale.ROOT);
        String normalizedIdem = normalizeBlankToNull(idempotencyKey);
        try {
            return transactionTemplate.execute(status ->
                    placeGuestOrderInTransaction(request, normalizedEmail, normalizedIdem));
        } catch (DataIntegrityViolationException ex) {
            PlaceOrderResponse replay = replayExistingOrder(
                    normalizedIdem, request.paymentMethod(), null, normalizedEmail);
            if (replay != null) {
                log.info("Idempotent replay after concurrent guest order insert for idempotencyKey={}", normalizedIdem);
                return replay;
            }
            throw ex;
        }
    }

    private PlaceOrderResponse placeGuestOrderInTransaction(
            PlaceGuestOrderRequest request,
            String normalizedEmail,
            String normalizedIdem
    ) {
        String normalizedPhone = request.guestPhone().trim();

        PlaceOrderResponse existingReplay = replayExistingOrder(
                normalizedIdem, request.paymentMethod(), null, normalizedEmail);
        if (existingReplay != null) {
            return existingReplay;
        }

        // Gộp số lượng nếu guest gửi trùng variantId
        Map<Long, Integer> mergedQty = new LinkedHashMap<>();
        for (GuestOrderItemInput item : request.items()) {
            mergedQty.merge(item.variantId(), item.quantity(), Integer::sum);
        }
        List<LineInput> lines = mergedQty.entrySet().stream()
                .map(e -> new LineInput(e.getKey(), e.getValue()))
                .toList();

        ShippingInfo shipping = new ShippingInfo(
                request.recipientName().trim(),
                request.recipientPhone().trim(),
                request.shippingAddress().trim(),
                normalizeBlankToNull(request.shippingProvince())
        );

        return createOrderInternal(
                null,
                normalizedEmail,
                normalizedPhone,
                normalizedEmail,
                shipping,
                request.paymentMethod(),
                normalizeBlankToNull(request.note()),
                normalizeBlankToNull(request.voucherCode()),
                normalizedIdem,
                lines,
                ShippingMethod.fromNullable(request.shippingMethod()),
                normalizeBlankToNull(request.reservationToken()),
                false
        );
    }

    /**
     * Đọc lại đơn đã tồn tại cho cùng Idempotency-Key. Chạy ngoài transaction đã rollback
     * nên repository tự mở transaction mới; trả {@code null} nếu chưa có đơn nào.
     */
    private PlaceOrderResponse replayExistingOrder(
            String normalizedIdem,
            PaymentMethod paymentMethod,
            Long userId,
            String guestEmail
    ) {
        if (normalizedIdem == null) {
            return null;
        }
        Order existing = userId != null
                ? orderRepository.findByUserIdAndIdempotencyKey(userId, normalizedIdem).orElse(null)
                : orderRepository.findByGuestEmailAndIdempotencyKey(guestEmail, normalizedIdem).orElse(null);
        if (existing == null) {
            return null;
        }
        if (existing.getPaymentMethod() != paymentMethod) {
            throw new ConflictException(
                    "IDEMPOTENCY_CONFLICT",
                    "Idempotency-Key đã được sử dụng với dữ liệu đơn hàng khác."
            );
        }
        return new PlaceOrderResponse(
                orderSupport.buildOrderDetail(existing),
                new PaymentSessionResponse(existing.getPaymentMethod(), false, null, null)
        );
    }

    private PlaceOrderResponse createOrderInternal(
            Long userId,
            String guestEmail,
            String guestPhone,
            String notificationEmail,
            ShippingInfo shipping,
            PaymentMethod paymentMethod,
            String note,
            String voucherCode,
            String idempotencyKey,
            List<LineInput> rawLines,
            ShippingMethod shippingMethod,
            String reservationToken,
            boolean useStoreCredit
    ) {
        // Sắp xếp theo variantId ASC để tránh deadlock khi trừ kho đồng thời
        List<LineInput> sortedLines = rawLines.stream()
                .sorted(Comparator.comparing(LineInput::variantId))
                .toList();
        // Sinh mã đơn trước vòng lặp trừ kho để ghi vào sổ kho (stock_movements.reference_code).
        String orderCode = generateUniqueOrderCode();
        String zoneProvince = shipping.province() != null ? shipping.province() : shipping.shippingAddress();

        List<Long> variantIds = sortedLines.stream().map(LineInput::variantId).toList();
        Map<Long, VariantSnapshot> snapshots = catalogApi.findVariantSnapshots(variantIds);

        boolean hasPreorder = false;
        Integer preorderDepositPercent = null;
        for (LineInput line : sortedLines) {
            VariantSnapshot snap = snapshots.get(line.variantId());
            if (snap == null) {
                throw new NotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy phiên bản sản phẩm #" + line.variantId() + ".");
            }
            if (!snap.active()) {
                throw new ConflictException("VARIANT_UNAVAILABLE", "Sản phẩm " + snap.productName() + " hiện không còn kinh doanh.");
            }
            if (snap.isPreorder()) {
                hasPreorder = true;
                if (preorderDepositPercent == null && snap.preorderDepositPercent() != null) {
                    preorderDepositPercent = snap.preorderDepositPercent();
                }
            }
        }

        if (hasPreorder && paymentMethod == PaymentMethod.COD) {
            throw new BadRequestException(
                    "PREORDER_REQUIRES_SEPAY",
                    "Đơn đặt trước yêu cầu thanh toán đặt cọc qua SePay.",
                    "paymentMethod"
            );
        }

        Instant now = Instant.now(clock);
        Map<Long, ProductVariant> lockedVariants = Map.of();
        if (inventoryReservationService != null) {
            // Khóa bi quan toàn bộ variant theo thứ tự id ASC chống deadlock
            lockedVariants = inventoryReservationService.lockVariantsInOrder(variantIds);
        }

        BigDecimal subtotal = BigDecimal.ZERO;
        List<PreparedLine> preparedLines = new ArrayList<>(sortedLines.size());

        for (LineInput line : sortedLines) {
            VariantSnapshot snap = snapshots.get(line.variantId());
            if (inventoryReservationService != null) {
                ProductVariant lockedVariant = lockedVariants.get(line.variantId());
                if (lockedVariant != null) {
                    int available = inventoryReservationService.computeAvailableStock(
                            lockedVariant, reservationToken, now);
                    if (available < line.quantity()) {
                        throw new ConflictException(
                                "INSUFFICIENT_STOCK",
                                "Số lượng sản phẩm trong kho không đủ.",
                                "quantity"
                        );
                    }
                }
            }
            // Trừ tồn kho nguyên tử (atomic UPDATE stock = stock - qty WHERE stock >= qty), ghi vào sổ kho
            catalogApi.decreaseStockOrThrow(
                    line.variantId(),
                    line.quantity(),
                    StockMovementReason.ORDER_PLACED,
                    orderCode,
                    userId != null ? "CUSTOMER" : "GUEST",
                    userId,
                    null
            );

            BigDecimal lineTotal = snap.unitPrice().multiply(BigDecimal.valueOf(line.quantity()));
            subtotal = subtotal.add(lineTotal);
            preparedLines.add(new PreparedLine(snap, line.quantity(), lineTotal));
        }

        BigDecimal shippingFee = shippingFeeCalculator.calculateShippingFee(subtotal, zoneProvince, shippingMethod);
        BigDecimal discountAmount = BigDecimal.ZERO;
        BigDecimal effectiveShippingFee = shippingFee;
        String appliedVoucherCode = null;
        BigDecimal appliedVoucherBudget = BigDecimal.ZERO;
        if (voucherCode != null) {
            if (voucherApi == null) {
                throw new BadRequestException("VOUCHER_UNAVAILABLE", "Chức năng mã giảm giá chưa sẵn sàng.", "voucherCode");
            }
            AppliedVoucher applied = voucherApi.applyAndConsumeForOrder(
                    voucherCode, subtotal, shippingFee, userId, guestEmail);
            appliedVoucherCode = applied.code();
            discountAmount = applied.discountAmount() != null ? applied.discountAmount() : BigDecimal.ZERO;
            BigDecimal shippingDiscount = applied.shippingDiscount() != null
                    ? applied.shippingDiscount()
                    : BigDecimal.ZERO;
            appliedVoucherBudget = discountAmount.add(shippingDiscount);
            effectiveShippingFee = shippingFee.subtract(shippingDiscount).max(BigDecimal.ZERO);
        }
        BigDecimal storeCreditUsed = BigDecimal.ZERO;
        BigDecimal payableBeforeCredit = subtotal.add(effectiveShippingFee).subtract(discountAmount).max(BigDecimal.ZERO);
        if (useStoreCredit && userId != null && loyaltyApi != null && payableBeforeCredit.compareTo(BigDecimal.ZERO) > 0) {
            storeCreditUsed = loyaltyApi.spendStoreCreditForOrder(userId, payableBeforeCredit, orderCode);
            discountAmount = discountAmount.add(storeCreditUsed);
        }
        BigDecimal totalAmount = subtotal.add(effectiveShippingFee).subtract(discountAmount);
        boolean fullyCoveredByCredit = totalAmount.compareTo(BigDecimal.ZERO) == 0 && storeCreditUsed.compareTo(BigDecimal.ZERO) > 0;

        BigDecimal depositAmount = BigDecimal.ZERO;
        BigDecimal remainingAmount = BigDecimal.ZERO;
        if (hasPreorder && !fullyCoveredByCredit) {
            int percent = resolveDepositPercent(preorderDepositPercent);
            BigDecimal rounded = subtotal.multiply(BigDecimal.valueOf(percent))
                    .divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP)
                    .setScale(-3, RoundingMode.HALF_UP);
            if (rounded.compareTo(new BigDecimal("1000")) < 0) {
                rounded = new BigDecimal("1000");
            }
            if (rounded.compareTo(totalAmount) > 0) {
                rounded = totalAmount;
            }
            depositAmount = rounded;
            remainingAmount = totalAmount.subtract(depositAmount);
        }
        String orderType = hasPreorder ? "PREORDER" : "STANDARD";

        // CHỐT CHẶN F04: nếu Store Credit phủ 100% đơn (total == 0) thì bỏ qua SePay PG, đánh dấu PAID ngay
        PaymentStatus initialPaymentStatus = fullyCoveredByCredit ? PaymentStatus.PAID : PaymentStatus.UNPAID;
        Instant paymentExpiresAt = (!fullyCoveredByCredit && paymentMethod == PaymentMethod.SEPAY)
                ? now.plus(sePayProperties.checkoutTtlMinutes(), ChronoUnit.MINUTES)
                : null;

        Order order = Order.builder()
                .orderCode(orderCode)
                .userId(userId)
                .guestEmail(guestEmail)
                .guestPhone(guestPhone)
                .status(OrderStatus.PENDING)
                .paymentMethod(paymentMethod)
                .paymentStatus(initialPaymentStatus)
                .paymentExpiresAt(paymentExpiresAt)
                .subtotal(subtotal)
                .shippingFee(effectiveShippingFee)
                .discountAmount(discountAmount)
                .totalAmount(totalAmount)
                .depositAmount(depositAmount)
                .remainingAmount(remainingAmount)
                .orderType(orderType)
                .recipientName(shipping.recipientName())
                .recipientPhone(shipping.recipientPhone())
                .shippingAddressSnapshot(shipping.shippingAddress())
                .note(note)
                .idempotencyKey(idempotencyKey)
                .voucherCode(appliedVoucherCode)
                .build();
        order.setStoreCreditUsed(storeCreditUsed);
        Order savedOrder = orderRepository.saveAndFlush(order);

        List<OrderItem> entities = new ArrayList<>(preparedLines.size());
        for (PreparedLine pl : preparedLines) {
            VariantSnapshot s = pl.snapshot();
            entities.add(OrderItem.builder()
                    .orderId(savedOrder.getId())
                    .productId(s.productId())
                    .variantId(s.variantId())
                    .productNameSnapshot(s.productName())
                    .skuSnapshot(s.sku())
                    .colorSnapshot(s.colorName())
                    .sizeSnapshot(s.size())
                    .imageUrlSnapshot(s.imageUrl())
                    .unitPrice(s.unitPrice())
                    .quantity(pl.quantity())
                    .lineTotal(pl.lineTotal())
                    .fulfillmentGroup(s.isPreorder() ? "PREORDER" : "READY")
                    .build());
        }
        orderItemRepository.saveAll(entities);
        orderSupport.recordHistory(savedOrder.getId(), null, OrderStatus.PENDING, ActorType.CUSTOMER, userId, "Đơn hàng mới được tạo.");
        if (appliedVoucherCode != null) {
            voucherApi.recordVoucherUsage(
                    appliedVoucherCode, savedOrder.getId(), userId, guestEmail, appliedVoucherBudget);
        }

        // Chống trừ kho 2 lần: tiêu thụ phiếu giữ chỗ ngay trong cùng transaction cho cả COD lẫn SePay
        if (inventoryReservationService != null) {
            inventoryReservationService.consumeReservations(reservationToken, savedOrder.getId());
        }

        PaymentSessionResponse paymentSession;
        if (fullyCoveredByCredit) {
            paymentSession = new PaymentSessionResponse(paymentMethod, false, null, null);
        } else {
            BigDecimal paymentAmount = hasPreorder ? depositAmount : totalAmount;
            paymentSession = paymentApi.initiatePayment(
                    savedOrder.getId(),
                    savedOrder.getOrderCode(),
                    paymentMethod,
                    paymentAmount
            );
        }

        eventPublisher.publishEvent(new OrderPlacedEvent(
                savedOrder.getId(),
                savedOrder.getOrderCode(),
                savedOrder.getUserId(),
                notificationEmail,
                savedOrder.getTotalAmount(),
                paymentMethod.name()
        ));

        return new PlaceOrderResponse(orderSupport.buildOrderDetail(savedOrder), paymentSession);
    }

    private ShippingInfo resolveShippingInfo(Long userId, PlaceOrderRequest request) {
        if (request.addressId() != null) {
            AddressSnapshot addr = identityApi.findAddressSnapshot(userId, request.addressId())
                    .orElseThrow(() -> new NotFoundException("ADDRESS_NOT_FOUND", "Không tìm thấy địa chỉ giao hàng đã chọn."));
            return new ShippingInfo(addr.recipientName(), addr.phone(), addr.formattedAddress(),
                    normalizeBlankToNull(request.shippingProvince()));
        }
        String name = normalizeBlankToNull(request.recipientName());
        String phone = normalizeBlankToNull(request.recipientPhone());
        String address = normalizeBlankToNull(request.shippingAddress());
        if (name == null || phone == null || address == null) {
            throw new BadRequestException(
                    "SHIPPING_ADDRESS_REQUIRED",
                    "Vui lòng chọn địa chỉ đã lưu hoặc điền đầy đủ người nhận, SĐT và địa chỉ giao hàng.",
                    "addressId"
            );
        }
        return new ShippingInfo(name, phone, address,
                normalizeBlankToNull(request.shippingProvince()));
    }

    private String generateUniqueOrderCode() {
        int year = Year.now(clock.withZone(ZoneOffset.UTC)).getValue();
        for (int attempt = 0; attempt < 10; attempt++) {
            String candidate = "SO-" + year + "-" + randomOrderCodeSuffix();
            if (!orderRepository.existsByOrderCode(candidate)) {
                return candidate;
            }
        }
        // Fallback giữ cùng độ dài/mẫu mã: lấy thêm entropy từ thời điểm + random để tránh lặp lại mã số cũ.
        return "SO-" + year + "-" + randomOrderCodeSuffix();
    }

    private String randomOrderCodeSuffix() {
        StringBuilder suffix = new StringBuilder(ORDER_CODE_SUFFIX_LENGTH);
        for (int i = 0; i < ORDER_CODE_SUFFIX_LENGTH; i++) {
            suffix.append(ORDER_CODE_ALPHABET[RANDOM.nextInt(ORDER_CODE_ALPHABET.length)]);
        }
        return suffix.toString();
    }

    private static int resolveDepositPercent(Integer configuredPercent) {
        int percent = configuredPercent != null ? configuredPercent : 30;
        if (percent < 10) {
            percent = 10;
        }
        if (percent > 100) {
            percent = 100;
        }
        return percent;
    }

    private record LineInput(Long variantId, int quantity) {
    }

    private record PreparedLine(VariantSnapshot snapshot, int quantity, BigDecimal lineTotal) {
    }

    private record ShippingInfo(String recipientName, String recipientPhone, String shippingAddress, String province) {
    }
}
