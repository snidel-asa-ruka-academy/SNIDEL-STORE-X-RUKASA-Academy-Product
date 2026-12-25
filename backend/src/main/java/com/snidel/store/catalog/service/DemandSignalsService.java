package com.snidel.store.catalog.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.DemandSignalsResponse;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.restock.entity.RestockStatus;
import com.snidel.store.restock.repository.RestockSubscriptionRepository;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.wishlist.repository.WishlistItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DemandSignalsService {

    private final ProductRepository productRepository;
    private final RestockSubscriptionRepository restockSubscriptionRepository;
    private final WishlistItemRepository wishlistItemRepository;

    @Transactional(readOnly = true)
    public DemandSignalsResponse getDemandSignals(String slug) {
        String normalizedSlug = slug == null ? "" : slug.trim();
        Product product = productRepository
                .findBySlugAndStatusAndDeletedAtIsNull(normalizedSlug, CatalogStatus.ACTIVE)
                .orElseThrow(() -> new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));
        long waitingRestockCount = restockSubscriptionRepository
                .countByProductIdAndStatus(product.getId(), RestockStatus.WAITING);
        long wishlistCount = wishlistItemRepository.countByProductId(product.getId());
        return new DemandSignalsResponse(product.getSlug(), waitingRestockCount, wishlistCount);
    }
}
