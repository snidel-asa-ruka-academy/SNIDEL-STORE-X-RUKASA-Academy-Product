package com.snidel.store.lookbook.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.entity.ProductImage;
import com.snidel.store.catalog.repository.ProductImageRepository;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.identity.entity.User;
import com.snidel.store.identity.repository.UserRepository;
import com.snidel.store.lookbook.dto.request.CreateLookbookRequest;
import com.snidel.store.lookbook.dto.response.AdminLookbookResponse;
import com.snidel.store.lookbook.dto.response.LookbookItemResponse;
import com.snidel.store.lookbook.dto.response.LookbookResponse;
import com.snidel.store.lookbook.entity.UserLookbook;
import com.snidel.store.lookbook.entity.UserLookbookItem;
import com.snidel.store.lookbook.repository.LookbookReferralRepository;
import com.snidel.store.lookbook.repository.UserLookbookItemRepository;
import com.snidel.store.lookbook.repository.UserLookbookRepository;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserLookbookService {

    private static final int MIN_PRODUCTS = 2;
    private static final int MAX_PRODUCTS = 6;
    private static final int MAX_NOTE_LENGTH = 200;
    private static final int SLUG_PREFIX_MAX = 40;
    private static final String SLUG_ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");

    private final UserLookbookRepository lookbookRepository;
    private final UserLookbookItemRepository itemRepository;
    private final LookbookReferralRepository lookbookReferralRepository;
    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final IdentityApi identityApi;
    private final UserRepository userRepository;

    @Transactional
    public LookbookResponse create(String firebaseUid, CreateLookbookRequest request) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        List<Long> productIds = validateProductIds(request.productIds());
        Map<Long, Product> productsById = loadActiveProducts(productIds);
        Map<Long, String> notesByProductId = validateNotes(request.notes(), productIds);

        UserLookbook lookbook = UserLookbook.builder()
                .userId(user.id())
                .shareSlug(generateUniqueShareSlug(request.title()))
                .title(request.title().trim())
                .description(blankToNull(request.description()))
                .editionCode(blankToNull(request.editionCode()))
                .isPublic(true)
                .build();
        UserLookbook saved = lookbookRepository.save(lookbook);

        List<UserLookbookItem> items = new ArrayList<>(productIds.size());
        for (int i = 0; i < productIds.size(); i++) {
            Long productId = productIds.get(i);
            items.add(UserLookbookItem.builder()
                    .lookbookId(saved.getId())
                    .productId(productId)
                    .displayOrder(i)
                    .note(notesByProductId.get(productId))
                    .build());
        }
        List<UserLookbookItem> savedItems = itemRepository.saveAll(items);

        Map<Long, String> primaryImages = loadPrimaryImages(productIds);
        return toResponse(saved, savedItems, productsById, primaryImages, user.fullName(), 0L);
    }

    @Transactional(readOnly = true)
    public List<LookbookResponse> getMine(String firebaseUid) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        List<UserLookbook> lookbooks = lookbookRepository.findByUserIdOrderByCreatedAtDescIdDesc(user.id());
        if (lookbooks.isEmpty()) {
            return List.of();
        }
        List<Long> lookbookIds = lookbooks.stream().map(UserLookbook::getId).toList();
        Map<Long, List<UserLookbookItem>> itemsByLookbookId = itemRepository
                .findByLookbookIdInOrderByLookbookIdAscDisplayOrderAscIdAsc(lookbookIds)
                .stream()
                .collect(Collectors.groupingBy(UserLookbookItem::getLookbookId));
        List<Long> productIds = itemsByLookbookId.values().stream()
                .flatMap(List::stream)
                .map(UserLookbookItem::getProductId)
                .distinct()
                .toList();
        Map<Long, Product> productsById = productRepository.findByIdIn(productIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity(), (a, b) -> a));
        Map<Long, String> primaryImages = loadPrimaryImages(productIds);

        return lookbooks.stream()
                .map(lookbook -> toResponse(
                        lookbook,
                        itemsByLookbookId.getOrDefault(lookbook.getId(), List.of()),
                        productsById,
                        primaryImages,
                        user.fullName(),
                        lookbookReferralRepository.countByLookbookId(lookbook.getId())
                ))
                .toList();
    }

    @Transactional
    public LookbookResponse getByShareSlug(String shareSlug) {
        UserLookbook lookbook = lookbookRepository.findByShareSlug(shareSlug)
                .filter(UserLookbook::isPublic)
                .orElseThrow(() -> new NotFoundException("LOOKBOOK_NOT_FOUND", "Không tìm thấy lookbook."));
        lookbookRepository.incrementViewCount(lookbook.getId());
        lookbook.setViewCount(lookbook.getViewCount() + 1);

        List<UserLookbookItem> items = itemRepository.findByLookbookIdOrderByDisplayOrderAscIdAsc(lookbook.getId());
        List<Long> productIds = items.stream()
                .map(UserLookbookItem::getProductId)
                .distinct()
                .toList();
        Map<Long, Product> productsById = productRepository.findByIdIn(productIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity(), (a, b) -> a));
        Map<Long, String> primaryImages = loadPrimaryImages(productIds);
        String creatorName = userRepository.findById(lookbook.getUserId())
                .map(User::getFullName)
                .orElse("");

        return toResponse(
                lookbook,
                items,
                productsById,
                primaryImages,
                creatorName,
                lookbookReferralRepository.countByLookbookId(lookbook.getId())
        );
    }

    @Transactional
    public void delete(String firebaseUid, Long id) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        UserLookbook lookbook = lookbookRepository.findByIdAndUserId(id, user.id())
                .orElseThrow(() -> new NotFoundException("LOOKBOOK_NOT_FOUND", "Không tìm thấy lookbook."));
        itemRepository.deleteByLookbookId(lookbook.getId());
        lookbookRepository.delete(lookbook);
    }

    // ---------------------------------------------------------------------
    // Admin operations
    // ---------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<AdminLookbookResponse> listAdminLookbooks() {
        List<UserLookbook> lookbooks = lookbookRepository.findAllByOrderByCreatedAtDescIdDesc();
        if (lookbooks.isEmpty()) {
            return List.of();
        }
        List<Long> lookbookIds = lookbooks.stream()
                .map(UserLookbook::getId)
                .toList();
        List<Long> userIds = lookbooks.stream()
                .map(UserLookbook::getUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, User> usersById = userIds.isEmpty()
                ? Map.of()
                : userRepository.findAllById(userIds).stream()
                        .collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a));
        Map<Long, Long> itemCountsByLookbookId = toCountMap(
                itemRepository.countGroupedByLookbookIdIn(lookbookIds));
        Map<Long, Long> referralCountsByLookbookId = toCountMap(
                lookbookReferralRepository.countGroupedByLookbookIdIn(lookbookIds));
        return lookbooks.stream()
                .map(lookbook -> toAdminResponse(
                        lookbook,
                        usersById.get(lookbook.getUserId()),
                        itemCountsByLookbookId.getOrDefault(lookbook.getId(), 0L),
                        referralCountsByLookbookId.getOrDefault(lookbook.getId(), 0L)
                ))
                .toList();
    }

    private static Map<Long, Long> toCountMap(List<Object[]> rows) {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : rows) {
            counts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return counts;
    }

    @Transactional
    public AdminLookbookResponse updateLookbookVisibility(Long id, boolean isPublic) {
        UserLookbook lookbook = lookbookRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("LOOKBOOK_NOT_FOUND", "Không tìm thấy lookbook."));
        lookbook.setPublic(isPublic);
        UserLookbook saved = lookbookRepository.save(lookbook);
        User creator = saved.getUserId() == null ? null : userRepository.findById(saved.getUserId()).orElse(null);
        return toAdminResponse(
                saved,
                creator,
                itemRepository.countByLookbookId(saved.getId()),
                lookbookReferralRepository.countByLookbookId(saved.getId())
        );
    }

    @Transactional
    public void adminDelete(Long id) {
        UserLookbook lookbook = lookbookRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("LOOKBOOK_NOT_FOUND", "Không tìm thấy lookbook."));
        itemRepository.deleteByLookbookId(lookbook.getId());
        lookbookRepository.delete(lookbook);
    }

    private static List<Long> validateProductIds(List<Long> productIds) {
        if (productIds == null || productIds.size() < MIN_PRODUCTS || productIds.size() > MAX_PRODUCTS) {
            throw new BadRequestException(
                    "LOOKBOOK_INVALID_ITEM_COUNT",
                    "Lookbook cần từ 2 đến 6 sản phẩm.",
                    "productIds"
            );
        }
        if (productIds.stream().anyMatch(Objects::isNull)) {
            throw new BadRequestException("LOOKBOOK_INVALID_PRODUCT", "Sản phẩm không hợp lệ.", "productIds");
        }
        if (productIds.stream().distinct().count() != productIds.size()) {
            throw new BadRequestException("LOOKBOOK_DUPLICATE_PRODUCT", "Sản phẩm trong lookbook không được trùng nhau.", "productIds");
        }
        return productIds;
    }

    private Map<Long, Product> loadActiveProducts(List<Long> productIds) {
        Map<Long, Product> productsById = productRepository.findByIdIn(productIds).stream()
                .filter(product -> product.getStatus() == CatalogStatus.ACTIVE && product.getDeletedAt() == null)
                .collect(Collectors.toMap(Product::getId, Function.identity(), (a, b) -> a));
        if (productsById.size() != productIds.size()) {
            throw new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm hợp lệ trong lookbook.");
        }
        return productsById;
    }

    private static Map<Long, String> validateNotes(Map<Long, String> notes, List<Long> productIds) {
        if (notes == null || notes.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> result = new LinkedHashMap<>();
        for (Long productId : productIds) {
            String note = blankToNull(notes.get(productId));
            if (note == null) {
                continue;
            }
            if (note.length() > MAX_NOTE_LENGTH) {
                throw new BadRequestException(
                        "LOOKBOOK_NOTE_TOO_LONG",
                        "Ghi chú sản phẩm tối đa 200 ký tự.",
                        "notes"
                );
            }
            result.put(productId, note);
        }
        return result;
    }

    private String generateUniqueShareSlug(String title) {
        String prefix = slugify(title);
        for (int attempt = 0; attempt < 5; attempt++) {
            String candidate = prefix + "-" + randomSuffix();
            if (!lookbookRepository.existsByShareSlug(candidate)) {
                return candidate;
            }
        }
        throw new ConflictException("LOOKBOOK_SLUG_COLLISION", "Không thể tạo mã chia sẻ, vui lòng thử lại.");
    }

    static String slugify(String title) {
        String normalized = Normalizer.normalize(title == null ? "" : title, Normalizer.Form.NFD);
        String ascii = DIACRITICS.matcher(normalized).replaceAll("")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase(Locale.ROOT);
        String slug = NON_ALNUM.matcher(ascii).replaceAll("-").replaceAll("^-+|-+$", "");
        if (slug.length() > SLUG_PREFIX_MAX) {
            slug = slug.substring(0, SLUG_PREFIX_MAX).replaceAll("-+$", "");
        }
        return slug.isEmpty() ? "my-select" : slug;
    }

    private static String randomSuffix() {
        StringBuilder sb = new StringBuilder(6);
        for (int i = 0; i < 6; i++) {
            sb.append(SLUG_ALPHABET.charAt(RANDOM.nextInt(SLUG_ALPHABET.length())));
        }
        return sb.toString();
    }

    private Map<Long, String> loadPrimaryImages(List<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> primaryImages = new HashMap<>();
        for (ProductImage image : productImageRepository
                .findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(productIds)) {
            primaryImages.putIfAbsent(image.getProductId(), image.getImageUrl());
        }
        return primaryImages;
    }

    private static LookbookResponse toResponse(
            UserLookbook lookbook,
            List<UserLookbookItem> items,
            Map<Long, Product> productsById,
            Map<Long, String> primaryImages,
            String creatorName,
            long referralCount
    ) {
        List<LookbookItemResponse> itemResponses = new ArrayList<>();
        BigDecimal totalPrice = BigDecimal.ZERO;
        for (UserLookbookItem item : items) {
            Product product = productsById.get(item.getProductId());
            if (product == null) {
                continue;
            }
            if (product.getBasePrice() != null) {
                totalPrice = totalPrice.add(product.getBasePrice());
            }
            itemResponses.add(new LookbookItemResponse(
                    product.getId(),
                    product.getSlug(),
                    product.getName(),
                    product.getBasePrice(),
                    product.getEditionCode(),
                    product.getEditLabel(),
                    primaryImages.get(product.getId()),
                    item.getNote(),
                    item.getDisplayOrder()
            ));
        }
        return new LookbookResponse(
                lookbook.getId(),
                lookbook.getShareSlug(),
                lookbook.getTitle(),
                lookbook.getDescription(),
                lookbook.getEditionCode(),
                creatorName,
                lookbook.getViewCount(),
                lookbook.isPublic(),
                itemResponses,
                totalPrice,
                lookbook.getCreatedAt(),
                referralCount
        );
    }

    private static AdminLookbookResponse toAdminResponse(
            UserLookbook lookbook,
            User creator,
            long itemCount,
            long referralCount
    ) {
        return new AdminLookbookResponse(
                lookbook.getId(),
                lookbook.getShareSlug(),
                lookbook.getTitle(),
                lookbook.getEditionCode(),
                creator != null ? creator.getFullName() : null,
                creator != null ? creator.getEmail() : null,
                itemCount,
                lookbook.getViewCount(),
                referralCount,
                lookbook.isPublic(),
                lookbook.getCreatedAt()
        );
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
