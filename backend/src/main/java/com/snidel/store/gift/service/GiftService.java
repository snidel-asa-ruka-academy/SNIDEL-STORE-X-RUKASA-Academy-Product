package com.snidel.store.gift.service;

import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.domain.StockMovementReason;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.entity.ProductImage;
import com.snidel.store.catalog.entity.ProductVariant;
import com.snidel.store.catalog.repository.ProductImageRepository;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.gift.dto.request.ClaimGiftRequest;
import com.snidel.store.gift.dto.request.CreateGiftRequest;
import com.snidel.store.gift.dto.response.AdminGiftSummaryResponse;
import com.snidel.store.gift.dto.response.GiftCardResponse;
import com.snidel.store.gift.dto.response.GiftCreatedResponse;
import com.snidel.store.gift.dto.response.GiftVariantResponse;
import com.snidel.store.gift.entity.GiftOrder;
import com.snidel.store.gift.repository.GiftOrderRepository;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.inventory.service.InventoryReservationService;
import com.snidel.store.order.domain.ActorType;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.OrderItem;
import com.snidel.store.order.entity.OrderStatusHistory;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.order.repository.OrderStatusHistoryRepository;
import com.snidel.store.payment.api.PaymentApi;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.shared.config.SePayProperties;
import com.snidel.store.shared.event.GiftClaimedEvent;
import com.snidel.store.shared.event.OrderStatusChangedEvent;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GiftService {

    public static final String STATUS_PENDING_PAYMENT = "PENDING_PAYMENT";
    public static final String STATUS_PAID_PENDING_CLAIM = "PAID_PENDING_CLAIM";
    public static final String STATUS_PENDING_CLAIM = "PENDING_CLAIM";
    public static final String STATUS_CLAIMED = "CLAIMED";
    public static final String STATUS_EXPIRED = "EXPIRED";

    public static final String PAYMENT_UNPAID = "UNPAID";
    public static final String PAYMENT_PAID = "PAID";
    public static final String PAYMENT_EXPIRED = "EXPIRED";

    private static final String CARD_THEME_DEFAULT = "1023";
    private static final String CARD_THEME_ALT = "1201";
    private static final String ORDER_TYPE_GIFT = "GIFT";
    private static final String GIFT_TOKEN_PREFIX = "gift_";
    private static final int GIFT_TOKEN_RANDOM_LENGTH = 16;
    private static final String TOKEN_ALPHABET = "0123456789abcdef";
    private static final int MAX_TOKEN_ATTEMPTS = 5;
    private static final char[] ORDER_CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ".toCharArray();
    private static final int ORDER_CODE_SUFFIX_LENGTH = 8;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final GiftOrderRepository giftOrderRepository;
    private final ProductRepository productRepository;
    private final ProductVariantRepository productVariantRepository;
    private final ProductImageRepository productImageRepository;
    private final IdentityApi identityApi;
    private final Clock clock;
    private final PaymentApi paymentApi;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final SePayProperties sePayProperties;
    private final InventoryReservationService inventoryReservationService;
    private final CatalogApi catalogApi;

    @Transactional
    public GiftCreatedResponse createGift(String firebaseUid, CreateGiftRequest request) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        Product product = productRepository
                .findBySlugAndStatusAndDeletedAtIsNull(request.productSlug().trim(), CatalogStatus.ACTIVE)
                .orElseThrow(() -> new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));

        Instant now = Instant.now(clock);
        String cardTheme = resolveCardTheme(request.cardTheme());
        Instant scheduledSendAt = validateScheduledSendAt(request.scheduledSendAt(), now);
        boolean prepaid = request.prepaid() == null || request.prepaid();

        String requestedEdition = blankToNull(request.editionCode());
        String editionCode = requestedEdition != null ? requestedEdition : product.getEditionCode();

        if (!prepaid) {
            GiftOrder giftOrder = GiftOrder.builder()
                    .giftToken(generateUniqueGiftToken())
                    .senderUserId(user.id())
                    .senderName(request.senderName().trim())
                    .recipientName(request.recipientName().trim())
                    .giftMessage(blankToNull(request.giftMessage()))
                    .productId(product.getId())
                    .editionCode(editionCode)
                    .status(STATUS_PENDING_CLAIM)
                    .paymentStatus(PAYMENT_UNPAID)
                    .cardTheme(cardTheme)
                    .build();
            GiftOrder saved = giftOrderRepository.save(giftOrder);
            return new GiftCreatedResponse(
                    saved.getGiftToken(),
                    saved.getStatus(),
                    product.getName(),
                    saved.getRecipientName(),
                    saved.getCreatedAt(),
                    saved.getCardTheme(),
                    saved.getPaymentStatus(),
                    null,
                    null,
                    null,
                    null,
                    null
            );
        }

        BigDecimal amountSnapshot = resolveAmountSnapshot(product);
        Order shadowOrder = Order.builder()
                .orderCode(generateUniqueOrderCode())
                .userId(user.id())
                .status(OrderStatus.PENDING)
                .paymentMethod(PaymentMethod.SEPAY)
                .paymentStatus(PaymentStatus.UNPAID)
                .paymentExpiresAt(now.plus(sePayProperties.checkoutTtlMinutes(), ChronoUnit.MINUTES))
                .subtotal(amountSnapshot)
                .shippingFee(BigDecimal.ZERO)
                .discountAmount(BigDecimal.ZERO)
                .totalAmount(amountSnapshot)
                .recipientName(request.recipientName().trim())
                .recipientPhone("PENDING_CLAIM")
                .shippingAddressSnapshot("Chờ người nhận nhập địa chỉ")
                .orderType(ORDER_TYPE_GIFT)
                .build();
        Order savedOrder = orderRepository.saveAndFlush(shadowOrder);

        PaymentSessionResponse paymentSession = paymentApi.initiatePayment(
                savedOrder.getId(), savedOrder.getOrderCode(), PaymentMethod.SEPAY, amountSnapshot);

        GiftOrder giftOrder = GiftOrder.builder()
                .giftToken(generateUniqueGiftToken())
                .senderUserId(user.id())
                .senderName(request.senderName().trim())
                .recipientName(request.recipientName().trim())
                .giftMessage(blankToNull(request.giftMessage()))
                .productId(product.getId())
                .editionCode(editionCode)
                .status(STATUS_PENDING_PAYMENT)
                .paymentStatus(PAYMENT_UNPAID)
                .cardTheme(cardTheme)
                .amountSnapshot(amountSnapshot)
                .scheduledSendAt(scheduledSendAt)
                .orderId(savedOrder.getId())
                .build();
        GiftOrder saved = giftOrderRepository.save(giftOrder);

        return new GiftCreatedResponse(
                saved.getGiftToken(),
                saved.getStatus(),
                product.getName(),
                saved.getRecipientName(),
                saved.getCreatedAt(),
                saved.getCardTheme(),
                saved.getPaymentStatus(),
                savedOrder.getOrderCode(),
                saved.getAmountSnapshot(),
                saved.getScheduledSendAt(),
                saved.getExpiresAt(),
                paymentSession
        );
    }

    @Transactional(readOnly = true)
    public GiftCardResponse getGiftCard(String token) {
        GiftOrder order = giftOrderRepository.findByGiftToken(token)
                .orElseThrow(() -> new NotFoundException("GIFT_NOT_FOUND", "Không tìm thấy thiệp quà tặng."));
        return toCardResponse(order);
    }

    @Transactional
    public GiftCardResponse claimGift(String token, ClaimGiftRequest request) {
        GiftOrder order = giftOrderRepository.findByGiftTokenForUpdate(token)
                .orElseThrow(() -> new NotFoundException("GIFT_NOT_FOUND", "Không tìm thấy thiệp quà tặng."));
        Instant now = Instant.now(clock);
        String status = order.getStatus();

        boolean legacyAllowed = STATUS_PENDING_CLAIM.equals(status) && order.getOrderId() == null;
        boolean prepaidAllowed = STATUS_PAID_PENDING_CLAIM.equals(status);

        if (!legacyAllowed && !prepaidAllowed) {
            if (STATUS_PENDING_PAYMENT.equals(status)) {
                throw new ConflictException("GIFT_NOT_PAID", "Thiệp quà chưa được thanh toán.");
            }
            if (STATUS_CLAIMED.equals(status)) {
                throw new ConflictException("GIFT_ALREADY_CLAIMED", "Thiệp quà này đã được nhận.");
            }
            if (STATUS_EXPIRED.equals(status)
                    || (order.getExpiresAt() != null && now.isAfter(order.getExpiresAt()))) {
                throw new ConflictException("GIFT_EXPIRED", "Thiệp quà đã hết hạn nhận.");
            }
            throw new ConflictException("GIFT_NOT_PAID", "Thiệp quà chưa sẵn sàng để nhận.");
        }
        if (order.getExpiresAt() != null && now.isAfter(order.getExpiresAt())) {
            throw new ConflictException("GIFT_EXPIRED", "Thiệp quà đã hết hạn nhận.");
        }
        if (order.getScheduledSendAt() != null && now.isBefore(order.getScheduledSendAt())) {
            throw new ConflictException("GIFT_NOT_READY_YET", "Thiệp quà chưa đến thời điểm gửi.");
        }

        Product product = productRepository.findById(order.getProductId())
                .orElseThrow(() -> new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));
        String primaryImageUrl = resolvePrimaryImageUrl(product.getId());

        ProductVariant variant;
        if (order.getOrderId() != null) {
            variant = lockVariantForClaim(request.variantId());
            if (variant == null
                    || !order.getProductId().equals(variant.getProductId())
                    || variant.getStatus() != CatalogStatus.ACTIVE) {
                throw new ConflictException(
                        "VARIANT_OUT_OF_STOCK",
                        "Biến thể sản phẩm đã hết hàng hoặc không thuộc sản phẩm này.",
                        "variantId"
                );
            }
            int available = availableStockForClaim(variant, now);
            if (available < 1) {
                throw new ConflictException(
                        "VARIANT_OUT_OF_STOCK",
                        "Biến thể sản phẩm đã hết hàng hoặc không thuộc sản phẩm này.",
                        "variantId"
                );
            }
            completePrepaidClaim(order, product, variant, request, primaryImageUrl, token);
        } else {
            variant = productVariantRepository.findById(request.variantId()).orElse(null);
            if (variant == null
                    || !order.getProductId().equals(variant.getProductId())
                    || variant.getStatus() != CatalogStatus.ACTIVE
                    || variant.getStock() <= 0) {
                throw new ConflictException(
                        "VARIANT_OUT_OF_STOCK",
                        "Biến thể sản phẩm đã hết hàng hoặc không thuộc sản phẩm này.",
                        "variantId"
                );
            }
        }

        order.setSelectedVariantId(variant.getId());
        order.setRecipientPhone(request.recipientPhone().trim());
        order.setShippingAddress(request.shippingAddress().trim());
        order.setStatus(STATUS_CLAIMED);
        order.setClaimedAt(now);
        GiftOrder saved = giftOrderRepository.save(order);
        return toCardResponse(saved);
    }

    private void completePrepaidClaim(
            GiftOrder giftOrder,
            Product product,
            ProductVariant variant,
            ClaimGiftRequest request,
            String primaryImageUrl,
            String token
    ) {
        Order shadowOrder = orderRepository.findByIdForUpdate(giftOrder.getOrderId())
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng quà tặng."));
        BigDecimal amountSnapshot = giftOrder.getAmountSnapshot() != null
                ? giftOrder.getAmountSnapshot()
                : BigDecimal.ZERO;

        // Chốt chặn 3: tôn trọng amount_snapshot đã thu, không kiểm tra giá hiện tại của variant
        catalogApi.decreaseStockOrThrow(
                variant.getId(),
                1,
                StockMovementReason.GIFT_CLAIMED,
                shadowOrder.getOrderCode(),
                "SYSTEM",
                null,
                "Gift claimed: " + token
        );

        OrderItem item = OrderItem.builder()
                .orderId(shadowOrder.getId())
                .productId(product.getId())
                .variantId(variant.getId())
                .productNameSnapshot(product.getName())
                .skuSnapshot(variant.getSku())
                .colorSnapshot(variant.getColorName())
                .sizeSnapshot(variant.getSize())
                .imageUrlSnapshot(primaryImageUrl)
                .unitPrice(amountSnapshot)
                .quantity(1)
                .lineTotal(amountSnapshot)
                .fulfillmentGroup("READY")
                .build();
        orderItemRepository.save(item);

        OrderStatus previous = shadowOrder.getStatus();
        shadowOrder.setRecipientPhone(request.recipientPhone().trim());
        shadowOrder.setShippingAddressSnapshot(request.shippingAddress().trim());
        shadowOrder.setStatus(OrderStatus.CONFIRMED);
        orderRepository.save(shadowOrder);

        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .orderId(shadowOrder.getId())
                .fromStatus(previous)
                .toStatus(OrderStatus.CONFIRMED)
                .actorType(ActorType.SYSTEM)
                .actorUserId(null)
                .reason("Gift claimed: " + token)
                .build());

        eventPublisher.publishEvent(new OrderStatusChangedEvent(
                shadowOrder.getId(),
                shadowOrder.getOrderCode(),
                shadowOrder.getUserId(),
                shadowOrder.getGuestEmail(),
                previous.name(),
                OrderStatus.CONFIRMED.name(),
                "Gift claimed: " + token
        ));
        eventPublisher.publishEvent(new GiftClaimedEvent(
                giftOrder.getId(),
                token,
                shadowOrder.getId(),
                shadowOrder.getOrderCode(),
                giftOrder.getRecipientName()
        ));
    }

    @Transactional(readOnly = true)
    public List<GiftCreatedResponse> getMyGifts(String firebaseUid) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        List<GiftOrder> orders = giftOrderRepository
                .findBySenderUserIdOrderByCreatedAtDescIdDesc(user.id());
        if (orders.isEmpty()) {
            return List.of();
        }
        List<Long> productIds = orders.stream()
                .map(GiftOrder::getProductId)
                .distinct()
                .toList();
        Map<Long, Product> productsById = productRepository.findByIdIn(productIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity(), (a, b) -> a));
        Map<Long, String> orderCodesById = loadOrderCodes(orders);
        return orders.stream()
                .map(order -> {
                    Product product = productsById.get(order.getProductId());
                    return new GiftCreatedResponse(
                            order.getGiftToken(),
                            order.getStatus(),
                            product != null ? product.getName() : null,
                            order.getRecipientName(),
                            order.getCreatedAt(),
                            order.getCardTheme(),
                            order.getPaymentStatus(),
                            order.getOrderId() != null ? orderCodesById.get(order.getOrderId()) : null,
                            order.getAmountSnapshot(),
                            order.getScheduledSendAt(),
                            order.getExpiresAt(),
                            null
                    );
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AdminGiftSummaryResponse> listAdminGifts(String status) {
        String statusFilter = blankToNull(status);
        List<GiftOrder> orders = statusFilter == null
                ? giftOrderRepository.findTop100ByOrderByCreatedAtDescIdDesc()
                : giftOrderRepository.findTop100ByStatusOrderByCreatedAtDescIdDesc(statusFilter);
        if (orders.isEmpty()) {
            return List.of();
        }

        List<Long> productIds = orders.stream()
                .map(GiftOrder::getProductId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, Product> productsById = productIds.isEmpty()
                ? Map.of()
                : productRepository.findByIdIn(productIds).stream()
                        .collect(Collectors.toMap(Product::getId, Function.identity(), (a, b) -> a));

        List<Long> variantIds = orders.stream()
                .map(GiftOrder::getSelectedVariantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, ProductVariant> variantsById = variantIds.isEmpty()
                ? Map.of()
                : productVariantRepository.findByIdIn(variantIds).stream()
                        .collect(Collectors.toMap(ProductVariant::getId, Function.identity(), (a, b) -> a));
        Map<Long, String> orderCodesById = loadOrderCodes(orders);

        return orders.stream()
                .map(order -> {
                    Product product = productsById.get(order.getProductId());
                    ProductVariant variant = order.getSelectedVariantId() == null
                            ? null
                            : variantsById.get(order.getSelectedVariantId());
                    return new AdminGiftSummaryResponse(
                            order.getId(),
                            order.getGiftToken(),
                            order.getStatus(),
                            order.getSenderName(),
                            product != null ? product.getSlug() : null,
                            product != null ? product.getName() : null,
                            order.getRecipientName(),
                            variant != null ? variant.getColorName() : null,
                            variant != null ? variant.getSize() : null,
                            order.getCreatedAt(),
                            order.getClaimedAt(),
                            order.getCardTheme(),
                            order.getPaymentStatus(),
                            order.getOrderId() != null ? orderCodesById.get(order.getOrderId()) : null,
                            order.getScheduledSendAt(),
                            order.getExpiresAt()
                    );
                })
                .toList();
    }

    private Map<Long, String> loadOrderCodes(List<GiftOrder> orders) {
        List<Long> orderIds = orders.stream()
                .map(GiftOrder::getOrderId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (orderIds.isEmpty() || orderRepository == null) {
            return Map.of();
        }
        List<Order> found = orderRepository.findAllById(orderIds);
        if (found == null) {
            return Map.of();
        }
        Map<Long, String> result = new HashMap<>();
        for (Order order : found) {
            if (order != null && order.getId() != null) {
                result.put(order.getId(), order.getOrderCode());
            }
        }
        return result;
    }

    private GiftCardResponse toCardResponse(GiftOrder order) {
        Product product = productRepository.findById(order.getProductId())
                .orElseThrow(() -> new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));

        List<GiftVariantResponse> availableVariants = productVariantRepository
                .findByProductIdAndStatusOrderByIdAsc(product.getId(), CatalogStatus.ACTIVE)
                .stream()
                .filter(variant -> variant.getStock() > 0)
                .map(variant -> new GiftVariantResponse(
                        variant.getId(),
                        variant.getColorName(),
                        variant.getColorHex(),
                        variant.getSize(),
                        variant.getStock()
                ))
                .toList();

        String primaryImageUrl = resolvePrimaryImageUrl(product.getId());

        Instant now = Instant.now(clock);
        boolean notReadyYet = order.getScheduledSendAt() != null && now.isBefore(order.getScheduledSendAt());
        boolean expired = order.getExpiresAt() != null && now.isAfter(order.getExpiresAt());
        boolean claimable = (STATUS_PAID_PENDING_CLAIM.equals(order.getStatus())
                || (STATUS_PENDING_CLAIM.equals(order.getStatus()) && order.getOrderId() == null))
                && !notReadyYet
                && !expired;

        return new GiftCardResponse(
                order.getGiftToken(),
                order.getSenderName(),
                order.getRecipientName(),
                order.getGiftMessage(),
                product.getName(),
                product.getSlug(),
                primaryImageUrl,
                order.getEditionCode(),
                order.getStatus(),
                availableVariants,
                order.getClaimedAt(),
                order.getCreatedAt(),
                order.getCardTheme(),
                claimable,
                notReadyYet,
                order.getExpiresAt()
        );
    }

    private String resolvePrimaryImageUrl(Long productId) {
        return productImageRepository
                .findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(productId))
                .stream()
                .map(ProductImage::getImageUrl)
                .findFirst()
                .orElse(null);
    }

    private BigDecimal resolveAmountSnapshot(Product product) {
        List<ProductVariant> activeVariants = productVariantRepository
                .findByProductIdAndStatusOrderByIdAsc(product.getId(), CatalogStatus.ACTIVE);
        BigDecimal maxPrice = null;
        if (activeVariants != null) {
            for (ProductVariant variant : activeVariants) {
                if (variant.getPrice() != null
                        && (maxPrice == null || variant.getPrice().compareTo(maxPrice) > 0)) {
                    maxPrice = variant.getPrice();
                }
            }
        }
        if (maxPrice != null) {
            return maxPrice;
        }
        return product.getBasePrice() != null ? product.getBasePrice() : BigDecimal.ZERO;
    }

    private ProductVariant lockVariantForClaim(Long variantId) {
        if (inventoryReservationService != null) {
            return inventoryReservationService.lockVariantsInOrder(List.of(variantId)).get(variantId);
        }
        return productVariantRepository.findById(variantId).orElse(null);
    }

    private int availableStockForClaim(ProductVariant variant, Instant now) {
        if (inventoryReservationService != null) {
            return inventoryReservationService.computeAvailableStock(variant, null, now);
        }
        return variant.getStock();
    }

    private String resolveCardTheme(String raw) {
        String theme = blankToNull(raw);
        if (theme == null) {
            return CARD_THEME_DEFAULT;
        }
        if (!CARD_THEME_DEFAULT.equals(theme) && !CARD_THEME_ALT.equals(theme)) {
            throw new BadRequestException(
                    "INVALID_CARD_THEME",
                    "Mẫu thiệp chỉ hỗ trợ 1023 hoặc 1201.",
                    "cardTheme"
            );
        }
        return theme;
    }

    private Instant validateScheduledSendAt(Instant scheduledSendAt, Instant now) {
        if (scheduledSendAt == null) {
            return null;
        }
        if (!scheduledSendAt.isAfter(now) || scheduledSendAt.isAfter(now.plus(30, ChronoUnit.DAYS))) {
            throw new BadRequestException(
                    "INVALID_SCHEDULED_SEND_AT",
                    "Thời điểm gửi quà phải nằm trong vòng 30 ngày kể từ bây giờ.",
                    "scheduledSendAt"
            );
        }
        return scheduledSendAt;
    }

    private String generateUniqueOrderCode() {
        int year = Year.now(clock.withZone(ZoneOffset.UTC)).getValue();
        for (int attempt = 0; attempt < 10; attempt++) {
            String candidate = "SO-" + year + "-" + randomOrderCodeSuffix();
            if (!orderRepository.existsByOrderCode(candidate)) {
                return candidate;
            }
        }
        return "SO-" + year + "-" + randomOrderCodeSuffix();
    }

    private String randomOrderCodeSuffix() {
        StringBuilder suffix = new StringBuilder(ORDER_CODE_SUFFIX_LENGTH);
        for (int i = 0; i < ORDER_CODE_SUFFIX_LENGTH; i++) {
            suffix.append(ORDER_CODE_ALPHABET[RANDOM.nextInt(ORDER_CODE_ALPHABET.length)]);
        }
        return suffix.toString();
    }

    private String generateUniqueGiftToken() {
        for (int attempt = 0; attempt < MAX_TOKEN_ATTEMPTS; attempt++) {
            StringBuilder sb = new StringBuilder(GIFT_TOKEN_PREFIX);
            for (int i = 0; i < GIFT_TOKEN_RANDOM_LENGTH; i++) {
                sb.append(TOKEN_ALPHABET.charAt(RANDOM.nextInt(TOKEN_ALPHABET.length())));
            }
            String candidate = sb.toString();
            if (!giftOrderRepository.existsByGiftToken(candidate)) {
                return candidate;
            }
        }
        throw new ConflictException("GIFT_TOKEN_COLLISION", "Không thể tạo mã thiệp quà, vui lòng thử lại.");
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
