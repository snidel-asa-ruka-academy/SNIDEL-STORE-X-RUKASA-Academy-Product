package com.snidel.store.closet.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.Category;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.entity.ProductImage;
import com.snidel.store.catalog.entity.ProductVariant;
import com.snidel.store.catalog.repository.CategoryRepository;
import com.snidel.store.catalog.repository.ProductImageRepository;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.closet.dto.request.CreateClosetItemRequest;
import com.snidel.store.closet.dto.response.ClosetItemResponse;
import com.snidel.store.closet.dto.response.ClosetMatchItem;
import com.snidel.store.closet.dto.response.ClosetMatchResponse;
import com.snidel.store.closet.dto.response.ClosetOverviewResponse;
import com.snidel.store.closet.dto.response.PurchasedClosetItemResponse;
import com.snidel.store.closet.entity.ClosetItem;
import com.snidel.store.closet.repository.ClosetItemRepository;
import com.snidel.store.closet.repository.ClosetPurchaseRepository;
import com.snidel.store.closet.repository.ClosetPurchaseRow;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ClosetService {

    private static final String SOURCE_PURCHASED = "PURCHASED";
    private static final String SOURCE_CUSTOM = "CUSTOM";

    private enum ClosetCategory {
        OUTERWEAR,
        KNITWEAR,
        DRESS,
        SKIRT,
        SHOES,
        BAGS,
        OTHER
    }

    private enum ColorTone {
        NEUTRAL,
        PASTEL,
        ACCENT
    }

    private static final Map<ClosetCategory, List<ClosetCategory>> PAIRINGS =
            new EnumMap<>(ClosetCategory.class);

    static {
        PAIRINGS.put(ClosetCategory.OUTERWEAR, List.of(
                ClosetCategory.DRESS, ClosetCategory.SKIRT, ClosetCategory.KNITWEAR,
                ClosetCategory.BAGS, ClosetCategory.SHOES));
        PAIRINGS.put(ClosetCategory.KNITWEAR, List.of(
                ClosetCategory.SKIRT, ClosetCategory.DRESS, ClosetCategory.OUTERWEAR,
                ClosetCategory.SHOES, ClosetCategory.BAGS));
        PAIRINGS.put(ClosetCategory.DRESS, List.of(
                ClosetCategory.BAGS, ClosetCategory.SHOES, ClosetCategory.KNITWEAR,
                ClosetCategory.OUTERWEAR));
        PAIRINGS.put(ClosetCategory.SKIRT, List.of(
                ClosetCategory.KNITWEAR, ClosetCategory.SHOES, ClosetCategory.OUTERWEAR,
                ClosetCategory.BAGS));
        PAIRINGS.put(ClosetCategory.SHOES, List.of(
                ClosetCategory.DRESS, ClosetCategory.SKIRT, ClosetCategory.OUTERWEAR,
                ClosetCategory.KNITWEAR, ClosetCategory.BAGS));
        PAIRINGS.put(ClosetCategory.BAGS, List.of(
                ClosetCategory.DRESS, ClosetCategory.OUTERWEAR, ClosetCategory.SKIRT,
                ClosetCategory.KNITWEAR, ClosetCategory.SHOES));
    }

    private static final List<String> NEUTRAL_KEYWORDS = List.of(
            "noir", "black", "đen", "ivory", "trắng", "white", "beige", "kem", "cream",
            "taupe", "greige", "gray", "grey", "xám", "charcoal", "brown", "nâu",
            "camel", "mocha", "sand", "nude", "oat", "off-white");
    private static final List<String> PASTEL_KEYWORDS = List.of(
            "blush", "hồng", "pink", "pastel", "mint", "lavender", "lilac", "tím nhạt",
            "sky", "baby blue", "light blue", "xanh nhạt", "peach", "đào", "butter",
            "lemon", "powder");

    private final ClosetItemRepository closetItemRepository;
    private final ClosetPurchaseRepository closetPurchaseRepository;
    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final ProductVariantRepository productVariantRepository;
    private final CategoryRepository categoryRepository;
    private final IdentityApi identityApi;

    @Transactional(readOnly = true)
    public ClosetOverviewResponse getOverview(String firebaseUid) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        List<PurchasedClosetItemResponse> purchasedItems = loadPurchasedItems(user.id());
        List<ClosetItemResponse> customItems = closetItemRepository
                .findByUserIdOrderByCreatedAtDescIdDesc(user.id())
                .stream()
                .map(ClosetService::toResponse)
                .toList();
        return new ClosetOverviewResponse(purchasedItems, customItems);
    }

    @Transactional
    public ClosetItemResponse addCustomItem(String firebaseUid, CreateClosetItemRequest request) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        String name = trimToNull(request.name());
        String category = trimToNull(request.category());
        if (name == null) {
            throw new BadRequestException(
                    "CLOSET_ITEM_NAME_REQUIRED",
                    "Tên món đồ không được để trống.",
                    "name"
            );
        }
        if (category == null) {
            throw new BadRequestException(
                    "CLOSET_ITEM_CATEGORY_REQUIRED",
                    "Danh mục không được để trống.",
                    "category"
            );
        }
        String imageUrl = trimToNull(request.imageUrl());
        if (imageUrl != null && !imageUrl.startsWith("https://")) {
            throw new BadRequestException(
                    "INVALID_IMAGE_URL",
                    "URL ảnh phải bắt đầu bằng https://.",
                    "imageUrl"
            );
        }

        ClosetItem item = ClosetItem.builder()
                .userId(user.id())
                .name(name)
                .category(category)
                .colorName(trimToNull(request.colorName()))
                .notes(trimToNull(request.notes()))
                .imageUrl(imageUrl)
                .build();
        return toResponse(closetItemRepository.save(item));
    }

    @Transactional
    public void deleteCustomItem(String firebaseUid, Long id) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        ClosetItem item = closetItemRepository.findByIdAndUserId(id, user.id())
                .orElseThrow(() -> new NotFoundException(
                        "CLOSET_ITEM_NOT_FOUND",
                        "Không tìm thấy món đồ trong tủ đồ."
                ));
        closetItemRepository.delete(item);
    }

    @Transactional(readOnly = true)
    public ClosetMatchResponse findMatches(String firebaseUid, String productSlug) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        Product product = productRepository
                .findBySlugAndStatusAndDeletedAtIsNull(productSlug, CatalogStatus.ACTIVE)
                .orElseThrow(() -> new NotFoundException(
                        "PRODUCT_NOT_FOUND",
                        "Không tìm thấy sản phẩm."
                ));

        Category targetCategory = categoryRepository.findById(product.getCategoryId())
                .orElse(null);
        ClosetCategory targetBucket = normalizeCategory(
                targetCategory != null ? targetCategory.getSlug() : null,
                targetCategory != null ? targetCategory.getName() : null
        );
        List<ClosetCategory> compatibleCategories = PAIRINGS.getOrDefault(
                targetBucket, List.of());
        if (compatibleCategories.isEmpty()) {
            return new ClosetMatchResponse(product.getSlug(), product.getName(), List.of());
        }

        List<String> targetColors = productVariantRepository
                .findByProductIdAndStatusOrderByIdAsc(product.getId(), CatalogStatus.ACTIVE)
                .stream()
                .map(ProductVariant::getColorName)
                .map(ClosetService::trimToNull)
                .filter(color -> color != null)
                .distinct()
                .toList();

        List<Candidate> candidates = loadMatchCandidates(user.id());
        List<ScoredMatch> scored = new ArrayList<>();
        for (Candidate candidate : candidates) {
            int categoryIndex = compatibleCategories.indexOf(candidate.bucket());
            if (categoryIndex < 0) {
                continue;
            }
            int categoryScore = (compatibleCategories.size() - categoryIndex) * 10;
            ColorEvaluation colorEvaluation = evaluateColor(targetColors, candidate.color());
            int editionBonus = editionBonus(product.getEditionCode(), candidate.editionCode());
            int score = categoryScore + colorEvaluation.score() + editionBonus;
            String reason = buildReason(product.getName(), candidate, colorEvaluation.note());
            scored.add(new ScoredMatch(score, candidate, reason));
        }

        scored.sort(Comparator
                .comparingInt(ScoredMatch::score).reversed()
                .thenComparing(match -> sourceOrder(match.candidate().source()))
                .thenComparing(match -> match.candidate().itemName(),
                        Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(match -> match.candidate().category(),
                        Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));

        List<ClosetMatchItem> matches = scored.stream()
                .map(match -> new ClosetMatchItem(
                        match.candidate().source(),
                        match.candidate().itemName(),
                        match.candidate().category(),
                        match.reason(),
                        match.candidate().color()
                ))
                .toList();
        return new ClosetMatchResponse(product.getSlug(), product.getName(), matches);
    }

    private List<PurchasedClosetItemResponse> loadPurchasedItems(Long userId) {
        Map<Long, ClosetPurchaseRow> latestByProduct = latestPurchases(userId);
        List<Long> productIds = new ArrayList<>(latestByProduct.keySet());
        Map<Long, Product> productsById = loadProducts(productIds);
        Map<Long, String> primaryImages = loadPrimaryImages(productIds);

        return latestByProduct.values().stream()
                .map(row -> {
                    Product product = productsById.get(row.productId());
                    String imageUrl = trimToNull(row.imageUrl());
                    if (imageUrl == null) {
                        imageUrl = primaryImages.get(row.productId());
                    }
                    return new PurchasedClosetItemResponse(
                            row.productId(),
                            product != null ? product.getName() : row.productName(),
                            product != null ? product.getSlug() : null,
                            row.color(),
                            row.size(),
                            imageUrl,
                            row.orderCode(),
                            row.purchasedAt()
                    );
                })
                .toList();
    }

    private Map<Long, ClosetPurchaseRow> latestPurchases(Long userId) {
        Map<Long, ClosetPurchaseRow> latestByProduct = new LinkedHashMap<>();
        for (ClosetPurchaseRow row : closetPurchaseRepository.findCompletedPurchaseRows(userId)) {
            latestByProduct.putIfAbsent(row.productId(), row);
        }
        return latestByProduct;
    }

    private Map<Long, Product> loadProducts(List<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return productRepository.findByIdIn(productIds).stream()
                .collect(Collectors.toMap(
                        Product::getId,
                        Function.identity(),
                        (first, second) -> first
                ));
    }

    private Map<Long, String> loadPrimaryImages(List<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> primaryImageByProductId = new HashMap<>();
        for (ProductImage image : productImageRepository
                .findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(productIds)) {
            primaryImageByProductId.putIfAbsent(image.getProductId(), image.getImageUrl());
        }
        return primaryImageByProductId;
    }

    private List<Candidate> loadMatchCandidates(Long userId) {
        List<Candidate> candidates = new ArrayList<>();
        Map<Long, ClosetPurchaseRow> latestByProduct = latestPurchases(userId);
        List<Long> productIds = new ArrayList<>(latestByProduct.keySet());
        Map<Long, Product> productsById = loadProducts(productIds);
        Map<Long, Optional<Category>> categoryCache = new HashMap<>();

        for (ClosetPurchaseRow row : latestByProduct.values()) {
            Product product = productsById.get(row.productId());
            if (product == null) {
                continue;
            }
            Category category = categoryCache
                    .computeIfAbsent(product.getCategoryId(), categoryRepository::findById)
                    .orElse(null);
            ClosetCategory bucket = normalizeCategory(
                    category != null ? category.getSlug() : null,
                    category != null ? category.getName() : null
            );
            if (bucket == ClosetCategory.OTHER) {
                continue;
            }
            String categoryLabel = category != null ? category.getName() : null;
            candidates.add(new Candidate(
                    SOURCE_PURCHASED,
                    product.getName(),
                    categoryLabel,
                    bucket,
                    trimToNull(row.color()),
                    product.getEditionCode()
            ));
        }

        for (ClosetItem item : closetItemRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId)) {
            ClosetCategory bucket = normalizeCategory(item.getCategory());
            if (bucket == ClosetCategory.OTHER) {
                continue;
            }
            candidates.add(new Candidate(
                    SOURCE_CUSTOM,
                    item.getName(),
                    item.getCategory(),
                    bucket,
                    trimToNull(item.getColorName()),
                    null
            ));
        }
        return candidates;
    }

    private static ClosetCategory normalizeCategory(String... rawValues) {
        StringBuilder joined = new StringBuilder();
        for (String raw : rawValues) {
            if (raw != null && !raw.isBlank()) {
                joined.append(' ').append(raw.toLowerCase(Locale.ROOT));
            }
        }
        if (joined.isEmpty()) {
            return ClosetCategory.OTHER;
        }
        String value = joined.toString();
        if (containsAny(value, "outerwear", "coat", "jacket", "blazer", "trench",
                "cape", "áo khoác", "khoác", "blazer", "vest")) {
            return ClosetCategory.OUTERWEAR;
        }
        if (containsAny(value, "dresses", "dress", "đầm", "váy liền", "jumpsuit")) {
            return ClosetCategory.DRESS;
        }
        if (containsAny(value, "skirts", "skirt", "chân váy")) {
            return ClosetCategory.SKIRT;
        }
        if (containsAny(value, "knitwear", "knit", "cardigan", "sweater", "blouse",
                "top", "áo len", "len", "áo kiểu", "áo sơ mi")) {
            return ClosetCategory.KNITWEAR;
        }
        if (containsAny(value, "shoes", "shoe", "boot", "pump", "heel", "giày",
                "cao gót")) {
            return ClosetCategory.SHOES;
        }
        if (containsAny(value, "bags", "bag", "túi", "clutch")) {
            return ClosetCategory.BAGS;
        }
        return ClosetCategory.OTHER;
    }

    private static boolean containsAny(String value, String... keywords) {
        for (String keyword : keywords) {
            if (value.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private static ColorEvaluation evaluateColor(List<String> targetColors, String candidateColor) {
        if (candidateColor == null) {
            return new ColorEvaluation(1, null);
        }
        if (targetColors.isEmpty()) {
            return new ColorEvaluation(1, null);
        }
        ColorEvaluation best = new ColorEvaluation(-1, null);
        for (String targetColor : targetColors) {
            ColorEvaluation evaluation = evaluateColorPair(targetColor, candidateColor);
            if (evaluation.score() > best.score()) {
                best = evaluation;
            }
        }
        return best;
    }

    private static ColorEvaluation evaluateColorPair(String targetColor, String candidateColor) {
        ColorTone targetTone = colorTone(targetColor);
        ColorTone candidateTone = colorTone(candidateColor);
        if (targetTone == ColorTone.NEUTRAL && candidateTone == ColorTone.NEUTRAL) {
            return new ColorEvaluation(
                    3, "Hai tông trung tính kết hợp thanh lịch và dễ ứng dụng.");
        }
        if ((targetTone == ColorTone.NEUTRAL && candidateTone == ColorTone.PASTEL)
                || (targetTone == ColorTone.PASTEL && candidateTone == ColorTone.NEUTRAL)) {
            return new ColorEvaluation(
                    3, "Sắc pastel và tông trung tính cân bằng mềm mại cho tổng thể.");
        }
        if (targetTone == ColorTone.PASTEL && candidateTone == ColorTone.PASTEL) {
            return new ColorEvaluation(
                    2, "Hai sắc pastel hài hòa, ngọt ngào và đồng điệu.");
        }
        if (targetColor.equalsIgnoreCase(candidateColor)) {
            return new ColorEvaluation(
                    2, "Cùng tông " + candidateColor + " tạo tổng thể đồng điệu.");
        }
        return new ColorEvaluation(1, null);
    }

    private static ColorTone colorTone(String color) {
        String normalized = color.toLowerCase(Locale.ROOT);
        if (containsAny(normalized, NEUTRAL_KEYWORDS.toArray(String[]::new))) {
            return ColorTone.NEUTRAL;
        }
        if (containsAny(normalized, PASTEL_KEYWORDS.toArray(String[]::new))) {
            return ColorTone.PASTEL;
        }
        return ColorTone.ACCENT;
    }

    private static int editionBonus(String targetEdition, String candidateEdition) {
        if (targetEdition == null || targetEdition.isBlank()
                || candidateEdition == null || candidateEdition.isBlank()) {
            return 0;
        }
        return targetEdition.equalsIgnoreCase(candidateEdition) ? 2 : 0;
    }

    private static String buildReason(String targetName, Candidate candidate, String colorNote) {
        String itemSuffix = SOURCE_PURCHASED.equals(candidate.source())
                ? " bạn đã mua"
                : " trong tủ đồ của bạn";
        String reason = "Chiếc " + targetName + " này phối rất hài hòa cùng "
                + candidate.itemName() + itemSuffix + ".";
        if (colorNote != null && !colorNote.isBlank()) {
            reason = reason + " " + colorNote;
        }
        return reason;
    }

    private static int sourceOrder(String source) {
        return SOURCE_PURCHASED.equals(source) ? 0 : 1;
    }

    private static ClosetItemResponse toResponse(ClosetItem item) {
        return new ClosetItemResponse(
                item.getId(),
                item.getName(),
                item.getCategory(),
                item.getColorName(),
                item.getNotes(),
                item.getImageUrl(),
                item.getCreatedAt()
        );
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private record Candidate(
            String source,
            String itemName,
            String category,
            ClosetCategory bucket,
            String color,
            String editionCode
    ) {
    }

    private record ColorEvaluation(int score, String note) {
    }

    private record ScoredMatch(int score, Candidate candidate, String reason) {
    }
}
