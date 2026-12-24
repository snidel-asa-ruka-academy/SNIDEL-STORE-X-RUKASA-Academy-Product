package com.snidel.store.restock.service;

import com.snidel.store.catalog.entity.ProductVariant;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.restock.dto.request.RestockSubscriptionRequest;
import com.snidel.store.restock.dto.response.RestockSubscriptionResponse;
import com.snidel.store.restock.entity.RestockSubscription;
import com.snidel.store.restock.repository.RestockSubscriptionRepository;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class RestockSubscriptionService {

    private final RestockSubscriptionRepository subscriptionRepository;
    private final ProductVariantRepository variantRepository;

    public RestockSubscriptionResponse subscribe(RestockSubscriptionRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        ProductVariant variant = variantRepository.findById(request.variantId())
                .orElseThrow(() -> new NotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy biến thể sản phẩm."));

        return subscriptionRepository.findByVariantIdAndEmail(variant.getId(), email)
                .map(RestockSubscriptionService::toResponse)
                .orElseGet(() -> create(variant, email));
    }

    // No outer @Transactional: a concurrent duplicate violates the unique key, and catching it
    // outside a transaction lets us re-read the winner cleanly instead of returning 500/409.
    private RestockSubscriptionResponse create(ProductVariant variant, String email) {
        RestockSubscription subscription = RestockSubscription.builder()
                .productId(variant.getProductId())
                .variantId(variant.getId())
                .email(email)
                .build();
        try {
            return toResponse(subscriptionRepository.saveAndFlush(subscription));
        } catch (DataIntegrityViolationException ex) {
            return subscriptionRepository.findByVariantIdAndEmail(variant.getId(), email)
                    .map(RestockSubscriptionService::toResponse)
                    .orElseThrow(() -> ex);
        }
    }

    private static RestockSubscriptionResponse toResponse(RestockSubscription s) {
        return new RestockSubscriptionResponse(
                s.getId(),
                s.getProductId(),
                s.getVariantId(),
                s.getEmail(),
                s.getStatus(),
                s.getCreatedAt(),
                s.getNotifiedAt()
        );
    }
}
