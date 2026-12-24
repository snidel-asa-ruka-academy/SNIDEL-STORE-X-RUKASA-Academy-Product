package com.snidel.store.wishlist.service;

import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.entity.ProductImage;
import com.snidel.store.catalog.repository.ProductImageRepository;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.wishlist.dto.response.WishlistItemResponse;
import com.snidel.store.wishlist.entity.WishlistItem;
import com.snidel.store.wishlist.repository.WishlistItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WishlistService {

    private final WishlistItemRepository wishlistItemRepository;
    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final IdentityApi identityApi;

    @Transactional(readOnly = true)
    public List<WishlistItemResponse> listWishlist(String firebaseUid) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        List<WishlistItem> items = wishlistItemRepository
                .findByUserIdOrderByCreatedAtDescIdDesc(user.id());
        if (items.isEmpty()) {
            return List.of();
        }

        List<Long> productIds = items.stream()
                .map(WishlistItem::getProductId)
                .distinct()
                .toList();
        Map<Long, Product> productsById = productRepository.findByIdIn(productIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity(), (a, b) -> a));
        Map<Long, String> primaryImageByProductId = new HashMap<>();
        for (ProductImage image : productImageRepository
                .findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(productIds)) {
            primaryImageByProductId.putIfAbsent(image.getProductId(), image.getImageUrl());
        }

        return items.stream()
                .filter(item -> productsById.containsKey(item.getProductId()))
                .map(item -> toResponse(
                        item,
                        productsById.get(item.getProductId()),
                        primaryImageByProductId.get(item.getProductId())
                ))
                .toList();
    }

    @Transactional
    public WishlistItemResponse addToWishlist(String firebaseUid, Long productId) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        Product product = productRepository.findByIdAndDeletedAtIsNull(productId)
                .orElseThrow(() -> new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));
        String primaryImageUrl = primaryImageUrl(productId);

        WishlistItem item = wishlistItemRepository.findByUserIdAndProductId(user.id(), productId)
                .orElseGet(() -> wishlistItemRepository.save(WishlistItem.builder()
                        .userId(user.id())
                        .productId(productId)
                        .build()));
        return toResponse(item, product, primaryImageUrl);
    }

    @Transactional
    public void removeFromWishlist(String firebaseUid, Long productId) {
        AuthenticatedUser user = identityApi.requireActiveUser(firebaseUid);
        wishlistItemRepository.findByUserIdAndProductId(user.id(), productId)
                .ifPresent(wishlistItemRepository::delete);
    }

    private String primaryImageUrl(Long productId) {
        return productImageRepository
                .findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(productId))
                .stream()
                .map(ProductImage::getImageUrl)
                .findFirst()
                .orElse(null);
    }

    private static WishlistItemResponse toResponse(
            WishlistItem item,
            Product product,
            String primaryImageUrl
    ) {
        return new WishlistItemResponse(
                item.getId(),
                product.getId(),
                product.getSlug(),
                product.getName(),
                product.getBasePrice(),
                primaryImageUrl,
                product.getEditionCode(),
                item.getCreatedAt()
        );
    }
}
