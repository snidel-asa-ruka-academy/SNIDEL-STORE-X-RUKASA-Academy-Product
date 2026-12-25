package com.snidel.store.gift.service;

import com.snidel.store.catalog.domain.CatalogStatus;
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
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GiftService {

    public static final String STATUS_PENDING_CLAIM = "PENDING_CLAIM";
    public static final String STATUS_CLAIMED = "CLAIMED";

    private static final String GIFT_TOKEN_PREFIX = "gift_";
    private static final int GIFT_TOKEN_RANDOM_LENGTH = 16;
    private static final String TOKEN_ALPHABET = "0123456789abcdef";
    private static final int MAX_TOKEN_ATTEMPTS = 5;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final GiftOrderRepository giftOrderRepository;
    private final ProductRepository productRepository;
    private final ProductVariantRepository productVariantRepository;
    private final ProductImageRepository productImageRepository;
    private final IdentityApi identityApi;
    private final Clock clock;

    @Transactional
    public GiftCreatedResponse createGift(String firebaseUid, CreateGiftRequest request) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        Product product = productRepository
                .findBySlugAndStatusAndDeletedAtIsNull(request.productSlug().trim(), CatalogStatus.ACTIVE)
                .orElseThrow(() -> new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));

        String requestedEdition = blankToNull(request.editionCode());
        String editionCode = requestedEdition != null ? requestedEdition : product.getEditionCode();

        GiftOrder giftOrder = GiftOrder.builder()
                .giftToken(generateUniqueGiftToken())
                .senderUserId(user.id())
                .senderName(request.senderName().trim())
                .recipientName(request.recipientName().trim())
                .giftMessage(blankToNull(request.giftMessage()))
                .productId(product.getId())
                .editionCode(editionCode)
                .status(STATUS_PENDING_CLAIM)
                .build();
        GiftOrder saved = giftOrderRepository.save(giftOrder);

        return new GiftCreatedResponse(
                saved.getGiftToken(),
                saved.getStatus(),
                product.getName(),
                saved.getRecipientName(),
                saved.getCreatedAt()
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
        GiftOrder order = giftOrderRepository.findByGiftToken(token)
                .orElseThrow(() -> new NotFoundException("GIFT_NOT_FOUND", "Không tìm thấy thiệp quà tặng."));
        if (!STATUS_PENDING_CLAIM.equals(order.getStatus())) {
            throw new ConflictException("GIFT_ALREADY_CLAIMED", "Thiệp quà này đã được nhận.");
        }

        ProductVariant variant = productVariantRepository.findById(request.variantId()).orElse(null);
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

        order.setSelectedVariantId(variant.getId());
        order.setRecipientPhone(request.recipientPhone().trim());
        order.setShippingAddress(request.shippingAddress().trim());
        order.setStatus(STATUS_CLAIMED);
        order.setClaimedAt(clock.instant());
        GiftOrder saved = giftOrderRepository.save(order);
        return toCardResponse(saved);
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
        return orders.stream()
                .map(order -> {
                    Product product = productsById.get(order.getProductId());
                    return new GiftCreatedResponse(
                            order.getGiftToken(),
                            order.getStatus(),
                            product != null ? product.getName() : null,
                            order.getRecipientName(),
                            order.getCreatedAt()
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
                            order.getClaimedAt()
                    );
                })
                .toList();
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

        String primaryImageUrl = productImageRepository
                .findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(product.getId()))
                .stream()
                .map(ProductImage::getImageUrl)
                .findFirst()
                .orElse(null);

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
                order.getCreatedAt()
        );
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
