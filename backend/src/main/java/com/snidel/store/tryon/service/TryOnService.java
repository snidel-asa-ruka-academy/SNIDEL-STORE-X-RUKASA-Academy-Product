package com.snidel.store.tryon.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.tryon.client.GeminiTryOnClient;
import com.snidel.store.tryon.dto.response.TryOnResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class TryOnService {

    static final String STATUS_GENERATED = "GENERATED";
    static final String STATUS_FALLBACK_EDITORIAL = "FALLBACK_EDITORIAL";

    private final ProductRepository productRepository;
    private final GeminiTryOnClient geminiTryOnClient;

    @Transactional(readOnly = true)
    public TryOnResponse generateTryOn(
            byte[] personImageBytes,
            String personContentType,
            String productSlug,
            String editionCode
    ) {
        Product product = productRepository
                .findBySlugAndStatusAndDeletedAtIsNull(productSlug, CatalogStatus.ACTIVE)
                .orElseThrow(() -> new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));
        String effectiveEditionCode = resolveEditionCode(editionCode, product);

        if (!geminiTryOnClient.isConfigured()) {
            throw new ServiceUnavailableException(
                    "TRYON_NOT_CONFIGURED",
                    "Tính năng thử đồ ảo chưa được cấu hình. Vui lòng cấu hình GEMINI_API_KEY."
            );
        }

        try {
            GeminiTryOnClient.TryOnImageResult result = geminiTryOnClient.generate(
                    personImageBytes,
                    personContentType,
                    product.getName(),
                    product.getDescription(),
                    effectiveEditionCode
            );
            if (result != null && result.resultImageDataUrl() != null && !result.resultImageDataUrl().isBlank()) {
                String caption = firstNonBlank(result.stylingCaption(), buildEditorialCaption(product));
                return new TryOnResponse(
                        STATUS_GENERATED,
                        result.resultImageDataUrl(),
                        caption,
                        product.getName(),
                        effectiveEditionCode
                );
            }
        } catch (RuntimeException ex) {
            log.warn("Không thể tạo ảnh thử đồ cho sản phẩm {}: {}", product.getSlug(), ex.getMessage());
        }

        return new TryOnResponse(
                STATUS_FALLBACK_EDITORIAL,
                null,
                buildEditorialCaption(product),
                product.getName(),
                effectiveEditionCode
        );
    }

    private static String resolveEditionCode(String editionCode, Product product) {
        if (editionCode != null && !editionCode.isBlank()) {
            return editionCode.trim();
        }
        String productEdition = product.getEditionCode();
        return productEdition == null || productEdition.isBlank() ? null : productEdition.trim();
    }

    private static String buildEditorialCaption(Product product) {
        String stylingNote = product.getStylingNote();
        if (stylingNote != null && !stylingNote.isBlank()) {
            return stylingNote.trim();
        }
        String description = product.getDescription();
        if (description != null && !description.isBlank()) {
            return description.trim();
        }
        return "Khám phá cách phối " + product.getName() + " theo tinh thần Street × Formal.";
    }

    private static String firstNonBlank(String primary, String fallback) {
        return primary != null && !primary.isBlank() ? primary.trim() : fallback;
    }
}
