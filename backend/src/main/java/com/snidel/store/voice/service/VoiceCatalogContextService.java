package com.snidel.store.voice.service;

import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.ProductDetailResponse;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.dto.response.ProductVariantResponse;
import com.snidel.store.shared.dto.PageResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class VoiceCatalogContextService {

    public record CatalogSnapshot(
            String promptContext,
            Map<String, ProductSummaryResponse> productsBySlug,
            Map<String, List<ProductVariantResponse>> variantsBySlug
    ) {
    }

    private final CatalogApi catalogApi;

    public String buildCatalogContext(String editionCode) {
        return buildCatalogSnapshot(editionCode).promptContext();
    }

    public CatalogSnapshot buildCatalogSnapshot(String editionCode) {
        try {
            PageResponse<ProductSummaryResponse> page =
                    catalogApi.listAdminProducts(PageRequest.of(0, 20));
            List<ProductSummaryResponse> active = new ArrayList<>();
            if (page != null && page.items() != null) {
                for (ProductSummaryResponse product : page.items()) {
                    if (product != null && product.status() == CatalogStatus.ACTIVE) {
                        active.add(product);
                    }
                }
            }
            active.sort(Comparator.comparingInt(
                    (ProductSummaryResponse p) -> editionMatches(p, editionCode) ? 0 : 1));

            Map<String, ProductSummaryResponse> productsBySlug = new LinkedHashMap<>();
            Map<String, List<ProductVariantResponse>> variantsBySlug = new LinkedHashMap<>();
            for (ProductSummaryResponse product : active) {
                String slug = product.slug();
                if (slug == null || slug.isBlank()) {
                    continue;
                }
                productsBySlug.putIfAbsent(slug, product);
            }

            if (active.isEmpty()) {
                return new CatalogSnapshot(
                        "Hiện chưa có sản phẩm nào đang bán. Hãy tư vấn chung về bộ sưu tập SNIDEL và mời khách xem cửa hàng.",
                        Map.of(),
                        Map.of()
                );
            }

            StringBuilder builder = new StringBuilder();
            builder.append("Danh sách sản phẩm thật đang bán (chỉ được nhắc tới các sản phẩm này, không bịa thêm sản phẩm):");
            NumberFormat vnd = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
            for (ProductSummaryResponse product : active) {
                List<ProductVariantResponse> variants = loadActiveVariants(product.slug());
                if (product.slug() != null && !product.slug().isBlank()) {
                    variantsBySlug.put(product.slug(), variants);
                }
                builder.append(System.lineSeparator());
                builder.append("- ");
                builder.append(safe(product.name()));
                if (product.slug() != null && !product.slug().isBlank()) {
                    builder.append(" [slug: ").append(product.slug().trim()).append("]");
                }
                if (product.categoryName() != null && !product.categoryName().isBlank()) {
                    builder.append(" | Danh mục: ").append(product.categoryName().trim());
                }
                if (product.editionCode() != null && !product.editionCode().isBlank()) {
                    builder.append(" | Edition: ").append(product.editionCode().trim());
                }
                if (product.basePrice() != null) {
                    builder.append(" | Giá: ").append(vnd.format(product.basePrice())).append(" VND");
                }
                builder.append(" | Tình trạng: ").append(product.inStock() ? "còn hàng" : "hết hàng");
                if (editionMatches(product, editionCode)) {
                    builder.append(" | Ưu tiên nhắc tới sản phẩm này vì khớp bộ sưu tập đang xem.");
                }
                List<String> inStockVariantTexts = new ArrayList<>();
                for (ProductVariantResponse variant : variants) {
                    if (variant.stock() > 0) {
                        inStockVariantTexts.add(variant.colorName() + "/" + variant.size()
                                + " (id=" + variant.id() + ", tồn=" + variant.stock() + ")");
                    }
                }
                if (!inStockVariantTexts.isEmpty()) {
                    builder.append(" | Biến thể còn hàng: ").append(String.join("; ", inStockVariantTexts));
                }
            }
            return new CatalogSnapshot(builder.toString(), productsBySlug, variantsBySlug);
        } catch (RuntimeException ex) {
            log.warn("Không tải được catalog cho voice grounding: {}", ex.getMessage());
            return new CatalogSnapshot(
                    "Chưa tải được danh sách sản phẩm thật. Hãy tư vấn chung, tuyệt đối không bịa tên sản phẩm hay giá.",
                    Map.of(),
                    Map.of()
            );
        }
    }

    private List<ProductVariantResponse> loadActiveVariants(String slug) {
        if (slug == null || slug.isBlank()) {
            return List.of();
        }
        try {
            ProductDetailResponse detail = catalogApi.findPublicProductBySlug(slug).orElse(null);
            if (detail == null || detail.variants() == null) {
                return List.of();
            }
            List<ProductVariantResponse> activeVariants = new ArrayList<>();
            for (ProductVariantResponse variant : detail.variants()) {
                if (variant != null && variant.status() == CatalogStatus.ACTIVE) {
                    activeVariants.add(variant);
                }
            }
            return activeVariants;
        } catch (RuntimeException ex) {
            log.warn("Không tải được biến thể cho slug {}: {}", slug, ex.getMessage());
            return List.of();
        }
    }

    private boolean editionMatches(ProductSummaryResponse product, String editionCode) {
        if (editionCode == null || editionCode.isBlank()) {
            return false;
        }
        String code = product.editionCode();
        return code != null && code.trim().equalsIgnoreCase(editionCode.trim());
    }

    private String safe(String value) {
        return value == null || value.isBlank() ? "Sản phẩm SNIDEL" : value.trim();
    }
}
