package com.snidel.store.restock.service;

import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.entity.ProductVariant;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.restock.dto.request.RestockSubscriptionRequest;
import com.snidel.store.restock.dto.response.AdminRestockSubscriptionResponse;
import com.snidel.store.restock.dto.response.RestockSubscriptionResponse;
import com.snidel.store.restock.dto.response.RestockVariantSummaryResponse;
import com.snidel.store.restock.entity.RestockStatus;
import com.snidel.store.restock.entity.RestockSubscription;
import com.snidel.store.restock.repository.RestockSubscriptionRepository;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RestockSubscriptionService {

    private final RestockSubscriptionRepository subscriptionRepository;
    private final ProductVariantRepository variantRepository;
    private final ProductRepository productRepository;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;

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

    // ---------------------------------------------------------------------
    // Admin operations
    // ---------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<AdminRestockSubscriptionResponse> listAdminSubscriptions(RestockStatus statusFilter) {
        List<RestockSubscription> subscriptions = statusFilter == null
                ? subscriptionRepository.findAllByOrderByCreatedAtDescIdDesc()
                : subscriptionRepository.findByStatusOrderByCreatedAtDescIdDesc(statusFilter);
        Map<Long, ProductVariant> variantsById = loadVariantsById(subscriptions);
        Map<Long, Product> productsById = loadProductsById(subscriptions);
        return subscriptions.stream()
                .map(s -> toAdminResponse(
                        s,
                        variantsById.get(s.getVariantId()),
                        productsById.get(s.getProductId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RestockVariantSummaryResponse> summarizeWaitingByVariant() {
        List<Object[]> rows = subscriptionRepository.countByVariantIdForStatus(RestockStatus.WAITING);
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<Long> variantIds = rows.stream()
                .map(row -> ((Number) row[0]).longValue())
                .distinct()
                .toList();
        Map<Long, ProductVariant> variantsById = loadVariantsByIds(variantIds);
        List<Long> productIds = variantsById.values().stream()
                .map(ProductVariant::getProductId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, Product> productsById = loadProductsByIds(productIds);

        List<RestockVariantSummaryResponse> result = new ArrayList<>();
        for (Object[] row : rows) {
            Long variantId = ((Number) row[0]).longValue();
            long waitingCount = ((Number) row[1]).longValue();
            ProductVariant variant = variantsById.get(variantId);
            Product product = variant != null ? productsById.get(variant.getProductId()) : null;
            result.add(new RestockVariantSummaryResponse(
                    variantId,
                    variant != null ? variant.getProductId() : null,
                    product != null ? product.getName() : null,
                    product != null ? product.getSlug() : null,
                    variant != null ? variant.getSku() : null,
                    variant != null ? variant.getColorName() : null,
                    variant != null ? variant.getSize() : null,
                    variant != null ? variant.getStock() : null,
                    waitingCount
            ));
        }
        return result;
    }

    @Transactional
    public AdminRestockSubscriptionResponse notifySubscription(Long id) {
        RestockSubscription subscription = subscriptionRepository.findById(id)
                .orElseThrow(() -> new NotFoundException(
                        "RESTOCK_SUBSCRIPTION_NOT_FOUND", "Không tìm thấy đăng ký chờ hàng."));
        ProductVariant variant = variantRepository.findById(subscription.getVariantId()).orElse(null);
        Product product = productRepository.findById(subscription.getProductId()).orElse(null);

        if (subscription.getStatus() == RestockStatus.WAITING) {
            subscription.setStatus(RestockStatus.NOTIFIED);
            subscription.setNotifiedAt(Instant.now());
            subscriptionRepository.save(subscription);
            sendNotificationBestEffort(subscription, variant, product);
        }
        return toAdminResponse(subscription, variant, product);
    }

    @Transactional
    public List<AdminRestockSubscriptionResponse> notifyVariant(Long variantId) {
        List<RestockSubscription> waiting = subscriptionRepository
                .findByVariantIdAndStatus(variantId, RestockStatus.WAITING);
        if (waiting.isEmpty()) {
            return List.of();
        }
        ProductVariant variant = variantRepository.findById(variantId).orElse(null);
        Product product = variant != null
                ? productRepository.findById(variant.getProductId()).orElse(null)
                : null;
        Instant now = Instant.now();
        for (RestockSubscription subscription : waiting) {
            subscription.setStatus(RestockStatus.NOTIFIED);
            subscription.setNotifiedAt(now);
        }
        List<RestockSubscription> saved = subscriptionRepository.saveAll(waiting);
        for (RestockSubscription subscription : saved) {
            sendNotificationBestEffort(subscription, variant, product);
        }
        return saved.stream()
                .map(s -> toAdminResponse(s, variant, product))
                .toList();
    }

    /**
     * Best-effort hook called when a variant stock transitions from 0 to > 0.
     * Marks every WAITING subscription for the variant as NOTIFIED and logs/attempts email.
     * Never throws: a failure here must not roll back stock updates.
     */
    @Transactional
    public int notifyWaitingForVariant(Long variantId) {
        if (variantId == null) {
            return 0;
        }
        try {
            List<RestockSubscription> waiting = subscriptionRepository
                    .findByVariantIdAndStatus(variantId, RestockStatus.WAITING);
            if (waiting.isEmpty()) {
                return 0;
            }
            ProductVariant variant = variantRepository.findById(variantId).orElse(null);
            Product product = variant != null
                    ? productRepository.findById(variant.getProductId()).orElse(null)
                    : null;
            Instant now = Instant.now();
            for (RestockSubscription subscription : waiting) {
                subscription.setStatus(RestockStatus.NOTIFIED);
                subscription.setNotifiedAt(now);
            }
            subscriptionRepository.saveAll(waiting);
            for (RestockSubscription subscription : waiting) {
                sendNotificationBestEffort(subscription, variant, product);
            }
            return waiting.size();
        } catch (RuntimeException ex) {
            log.warn("Không thể thông báo restock cho variant {}: {}", variantId, ex.getMessage());
            return 0;
        }
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private void sendNotificationBestEffort(
            RestockSubscription subscription,
            ProductVariant variant,
            Product product
    ) {
        String productName = product != null ? product.getName() : "Sản phẩm";
        String variantLabel = variant != null
                ? variant.getColorName() + " / " + variant.getSize()
                : "";
        JavaMailSender mailSender = mailSenderProvider != null ? mailSenderProvider.getIfAvailable() : null;
        if (mailSender == null) {
            log.info("[Restock-Notify-LogOnly] to={} productId={} variantId={} product={} variant={}",
                    subscription.getEmail(), subscription.getProductId(), subscription.getVariantId(),
                    productName, variantLabel);
            return;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setTo(subscription.getEmail());
            message.setSubject("[SNIDEL × ASA & RUKA] Sản phẩm bạn đang chờ đã có hàng trở lại");
            message.setText("Xin chào,\n\n" + productName
                    + (variantLabel.isBlank() ? "" : " (" + variantLabel + ")")
                    + " đã có hàng trở lại. Mời bạn ghé cửa hàng SNIDEL để đặt mua sớm.\n\nTrân trọng.");
            mailSender.send(message);
        } catch (Exception ex) {
            log.warn("Không gửi được email restock tới {} (variantId={}): {}",
                    subscription.getEmail(), subscription.getVariantId(), ex.getMessage());
        }
    }

    private Map<Long, ProductVariant> loadVariantsById(List<RestockSubscription> subscriptions) {
        List<Long> variantIds = subscriptions.stream()
                .map(RestockSubscription::getVariantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return loadVariantsByIds(variantIds);
    }

    private Map<Long, ProductVariant> loadVariantsByIds(Collection<Long> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) {
            return Map.of();
        }
        return variantRepository.findByIdIn(variantIds).stream()
                .collect(Collectors.toMap(ProductVariant::getId, Function.identity(), (a, b) -> a, HashMap::new));
    }

    private Map<Long, Product> loadProductsById(List<RestockSubscription> subscriptions) {
        List<Long> productIds = subscriptions.stream()
                .map(RestockSubscription::getProductId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return loadProductsByIds(productIds);
    }

    private Map<Long, Product> loadProductsByIds(Collection<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        return productRepository.findByIdIn(productIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity(), (a, b) -> a, HashMap::new));
    }

    private static AdminRestockSubscriptionResponse toAdminResponse(
            RestockSubscription s,
            ProductVariant variant,
            Product product
    ) {
        return new AdminRestockSubscriptionResponse(
                s.getId(),
                s.getProductId(),
                product != null ? product.getName() : null,
                product != null ? product.getSlug() : null,
                s.getVariantId(),
                variant != null ? variant.getSku() : null,
                variant != null ? variant.getColorName() : null,
                variant != null ? variant.getSize() : null,
                variant != null ? variant.getStock() : null,
                s.getEmail(),
                s.getStatus(),
                s.getCreatedAt(),
                s.getNotifiedAt()
        );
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
