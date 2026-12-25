package com.snidel.store.voice.service;

import com.snidel.store.aftersales.service.CareGuideHelper;
import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.ProductDetailResponse;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.dto.response.ProductVariantResponse;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.review.api.ReviewApi;
import com.snidel.store.shared.dto.PageResponse;
import com.snidel.store.voucher.api.VoucherApi;
import com.snidel.store.voucher.api.VoucherSummary;
import com.snidel.store.voucher.domain.DiscountType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
public class VoiceCatalogContextService {

    private static final int MAX_RECENT_ORDERS = 2;
    private static final DateTimeFormatter ORDER_DATE_FORMATTER =
            DateTimeFormatter.ofPattern("dd/MM/yyyy").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private static final String SIZE_FIT_GUIDANCE = """
            Hướng dẫn chọn size chuẩn SNIDEL (form nữ chuẩn, độ co giãn tùy chất liệu; nếu phân vân giữa hai size hãy ưu tiên size lớn hơn cho dáng suông hoặc size nhỏ hơn cho dáng ôm):
            - XS: ngực 78-82 cm, eo 58-62 cm, hông 84-88 cm, phù hợp chiều cao 1m50-1m56.
            - S: ngực 82-86 cm, eo 62-66 cm, hông 88-92 cm, phù hợp chiều cao 1m55-1m62.
            - M: ngực 86-90 cm, eo 66-70 cm, hông 92-96 cm, phù hợp chiều cao 1m60-1m68.
            - L: ngực 90-96 cm, eo 70-76 cm, hông 96-102 cm, phù hợp chiều cao 1m66-1m75.
            Gợi ý dáng và độ dài váy theo chiều cao:
            - 1m50-1m57: chọn XS/S; váy ngắn hoặc đầm trên/ngang gối (dài khoảng 82-95 cm), áo lửng hoặc cardigan dáng ngắn để tôn chân.
            - 1m58-1m65: chọn S/M; đầm midi dài qua gối đến bắp chân (dài khoảng 100-115 cm), ưu tiên chiết eo cao.
            - 1m66-1m75: chọn M/L; đầm midi dài hoặc maxi (dài khoảng 115-130 cm), trench coat dài và chân váy dài tạo tỉ lệ cân đối.
            Khi khách cho chiều cao và số đo, hãy đối chiếu bảng trên để gợi ý size cụ thể và nêu ngắn gọn lý do vừa vặn; không bịa số đo ngoài bảng.
            """;

    public record CatalogSnapshot(
            String promptContext,
            Map<String, ProductSummaryResponse> productsBySlug,
            Map<String, List<ProductVariantResponse>> variantsBySlug
    ) {
    }

    private final CatalogApi catalogApi;
    private final VoucherApi voucherApi;
    private final ReviewApi reviewApi;
    private final OrderRepository orderRepository;

    @Autowired
    public VoiceCatalogContextService(
            CatalogApi catalogApi,
            ObjectProvider<VoucherApi> voucherApiProvider,
            ObjectProvider<ReviewApi> reviewApiProvider,
            ObjectProvider<OrderRepository> orderRepositoryProvider
    ) {
        this(catalogApi,
                voucherApiProvider != null ? voucherApiProvider.getIfAvailable() : null,
                reviewApiProvider != null ? reviewApiProvider.getIfAvailable() : null,
                orderRepositoryProvider != null ? orderRepositoryProvider.getIfAvailable() : null);
    }

    public VoiceCatalogContextService(CatalogApi catalogApi, VoucherApi voucherApi) {
        this(catalogApi, voucherApi, null, null);
    }

    public VoiceCatalogContextService(CatalogApi catalogApi, VoucherApi voucherApi, ReviewApi reviewApi) {
        this(catalogApi, voucherApi, reviewApi, null);
    }

    public VoiceCatalogContextService(
            CatalogApi catalogApi,
            VoucherApi voucherApi,
            ReviewApi reviewApi,
            OrderRepository orderRepository
    ) {
        this.catalogApi = catalogApi;
        this.voucherApi = voucherApi;
        this.reviewApi = reviewApi;
        this.orderRepository = orderRepository;
    }

    public VoiceCatalogContextService(CatalogApi catalogApi) {
        this(catalogApi, (VoucherApi) null, (ReviewApi) null, null);
    }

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
                        "Hiện chưa có sản phẩm nào đang bán. Hãy tư vấn chung về bộ sưu tập SNIDEL và mời khách xem cửa hàng.\n\n"
                                + voucherSection()
                                + SIZE_FIT_GUIDANCE + careGuideSection(),
                        Map.of(),
                        Map.of()
                );
            }

            Map<String, String> reviewSummaries = reviewSection(productsBySlug.keySet());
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
                List<String> outOfStockVariantTexts = new ArrayList<>();
                for (ProductVariantResponse variant : variants) {
                    if (variant.stock() > 0) {
                        inStockVariantTexts.add(variant.colorName() + "/" + variant.size()
                                + " (id=" + variant.id() + ", tồn=" + variant.stock() + ")");
                    } else {
                        outOfStockVariantTexts.add(variant.colorName() + "/" + variant.size()
                                + " [HẾT HÀNG - hỗ trợ Restock Alert trên trang sản phẩm]");
                    }
                }
                if (!inStockVariantTexts.isEmpty()) {
                    builder.append(" | Biến thể còn hàng: ").append(String.join("; ", inStockVariantTexts));
                }
                if (!outOfStockVariantTexts.isEmpty()) {
                    builder.append(" | Biến thể hết hàng: ").append(String.join("; ", outOfStockVariantTexts));
                }
                String reviewSummary = product.slug() != null ? reviewSummaries.get(product.slug().trim()) : null;
                if (reviewSummary != null && !reviewSummary.isBlank()) {
                    builder.append(" | ").append(reviewSummary.trim());
                }
            }
            builder.append(System.lineSeparator()).append(System.lineSeparator())
                    .append(voucherSection())
                    .append(SIZE_FIT_GUIDANCE)
                    .append(careGuideSection());
            return new CatalogSnapshot(builder.toString(), productsBySlug, variantsBySlug);
        } catch (RuntimeException ex) {
            log.warn("Không tải được catalog cho voice grounding: {}", ex.getMessage());
            return new CatalogSnapshot(
                    "Chưa tải được danh sách sản phẩm thật. Hãy tư vấn chung, tuyệt đối không bịa tên sản phẩm hay giá.\n\n"
                            + voucherSection()
                            + SIZE_FIT_GUIDANCE + careGuideSection(),
                    Map.of(),
                    Map.of()
            );
        }
    }

    public String buildRecentOrderStatusContext(Long userId) {
        if (userId == null || orderRepository == null) {
            return "";
        }
        try {
            Page<Order> recentOrders = orderRepository.findByUserIdOrderByCreatedAtDesc(
                    userId, PageRequest.of(0, MAX_RECENT_ORDERS));
            if (recentOrders == null || recentOrders.isEmpty() || recentOrders.getContent() == null) {
                return "";
            }
            List<String> summaries = new ArrayList<>();
            for (Order order : recentOrders.getContent()) {
                if (summaries.size() >= MAX_RECENT_ORDERS) {
                    break;
                }
                if (order == null) {
                    continue;
                }
                String orderCode = trimToNull(order.getOrderCode());
                if (orderCode == null) {
                    continue;
                }
                StringBuilder summary = new StringBuilder("- Mã đơn ").append(orderCode);
                summary.append(" | Trạng thái: ")
                        .append(order.getStatus() != null ? order.getStatus().name() : "KHÔNG RÕ");
                summary.append(" | Thanh toán: ")
                        .append(order.getPaymentStatus() != null ? order.getPaymentStatus().name() : "KHÔNG RÕ");
                if (order.getCreatedAt() != null) {
                    summary.append(" | Ngày tạo: ").append(ORDER_DATE_FORMATTER.format(order.getCreatedAt()));
                }
                summaries.add(summary.toString());
            }
            if (summaries.isEmpty()) {
                return "";
            }
            return "\n\nTrạng thái đơn hàng gần nhất của khách (chỉ dùng các trường an toàn: mã đơn, trạng thái, thanh toán, ngày tạo; "
                    + "tuyệt đối không nhắc hay suy diễn họ tên, số điện thoại, email hay địa chỉ giao hàng):\n"
                    + String.join("\n", summaries)
                    + "\n- Hướng dẫn đổi địa chỉ: đơn ở trạng thái PENDING hoặc CONFIRMED vẫn có thể đổi địa chỉ giao hàng trong trang /account; "
                    + "đơn SHIPPING, COMPLETED, CANCELLED, REJECTED hoặc DELIVERY_FAILED thì không đổi địa chỉ được. "
                    + "Không bịa thêm đơn hàng ngoài danh sách trên.";
        } catch (RuntimeException ex) {
            log.warn("Không tải được trạng thái đơn hàng cho voice: {}", ex.getMessage());
            return "";
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String careGuideSection() {
        StringBuilder builder = new StringBuilder();
        builder.append("Hướng dẫn bảo quản theo chất liệu (dùng khi khách hỏi cách giặt/ủi/bảo quản; ")
                .append("chỉ tư vấn đúng chất liệu của sản phẩm khách hỏi, nếu chưa rõ chất liệu hãy khuyên khách xem nhãn sản phẩm):");
        for (CareGuideHelper.CareGuide guide : CareGuideHelper.allGuides()) {
            builder.append(System.lineSeparator())
                    .append("- ")
                    .append(guide.materialLabel())
                    .append(": ")
                    .append(String.join(" ", guide.steps()));
        }
        builder.append(System.lineSeparator()).append(System.lineSeparator());
        return builder.toString();
    }

    private Map<String, String> reviewSection(Collection<String> slugs) {
        if (reviewApi == null || slugs == null || slugs.isEmpty()) {
            return Map.of();
        }
        try {
            Map<String, String> summaries = reviewApi.buildSummaryTexts(slugs);
            return summaries != null ? summaries : Map.of();
        } catch (RuntimeException ex) {
            log.warn("Không tải được đánh giá cho voice grounding: {}", ex.getMessage());
            return Map.of();
        }
    }

    private String voucherSection() {
        List<VoucherSummary> vouchers = loadActiveVouchers();
        if (vouchers.isEmpty()) {
            return "";
        }
        NumberFormat vnd = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
        StringBuilder builder = new StringBuilder();
        builder.append("Mã giảm giá đang hoạt động (chỉ được nhắc các mã này, không bịa thêm mã; ")
                .append("có thể gợi ý khách ghép thêm sản phẩm để đạt giá trị tối thiểu):");
        for (VoucherSummary voucher : vouchers) {
            builder.append(System.lineSeparator()).append("- ").append(voucher.code());
            builder.append(" — ").append(describeDiscount(voucher, vnd));
            if (voucher.minOrderAmount() != null && voucher.minOrderAmount().compareTo(BigDecimal.ZERO) > 0) {
                builder.append(", đơn tối thiểu ").append(vnd.format(voucher.minOrderAmount())).append(" VND");
            }
        }
        builder.append(System.lineSeparator()).append("- ").append(bestVoucherHint(null));
        builder.append(System.lineSeparator()).append(System.lineSeparator());
        return builder.toString();
    }

    /**
     * Deterministic best-voucher calculation for a given order amount/budget.
     * Returns an empty string when no active voucher is available.
     */
    public String bestVoucherHint(BigDecimal orderAmount) {
        List<VoucherSummary> vouchers = loadActiveVouchers();
        if (vouchers.isEmpty()) {
            return "";
        }
        NumberFormat vnd = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
        if (orderAmount == null || orderAmount.signum() <= 0) {
            return "Cách chọn voucher tốt nhất: so sánh số tiền giảm thực tế theo giá trị đơn — mã PERCENT giảm theo % (tối đa bằng mức giảm tối đa), mã FIXED chỉ dùng khi đơn đạt mức tối thiểu, mã FREESHIP dùng khi đơn đạt mức tối thiểu; nếu chưa đạt mức tối thiểu, nêu rõ còn thiếu bao nhiêu VND để khách cân nhắc thêm sản phẩm.";
        }
        VoucherSummary best = null;
        BigDecimal bestDiscount = BigDecimal.ZERO;
        List<String> gaps = new ArrayList<>();
        for (VoucherSummary voucher : vouchers) {
            BigDecimal minOrder = voucher.minOrderAmount() == null
                    ? BigDecimal.ZERO : voucher.minOrderAmount();
            if (orderAmount.compareTo(minOrder) < 0) {
                gaps.add(voucher.code() + " thiếu " + vnd.format(minOrder.subtract(orderAmount)) + " VND");
                continue;
            }
            BigDecimal discount = discountFor(voucher, orderAmount);
            if (best == null || discount.compareTo(bestDiscount) > 0) {
                best = voucher;
                bestDiscount = discount;
            }
        }
        StringBuilder builder = new StringBuilder("Gợi ý voucher tốt nhất cho đơn/ngân sách ")
                .append(vnd.format(orderAmount)).append(" VND: ");
        if (best == null) {
            builder.append("chưa mã nào đạt giá trị tối thiểu");
        } else {
            builder.append(best.code()).append(" (").append(describeDiscount(best, vnd));
            if (bestDiscount.signum() > 0) {
                builder.append(", giảm khoảng ").append(vnd.format(bestDiscount)).append(" VND");
            }
            builder.append(")");
        }
        if (!gaps.isEmpty()) {
            builder.append("; mã chưa đủ điều kiện: ").append(String.join(", ", gaps));
        }
        return builder.append(".").toString();
    }

    private BigDecimal discountFor(VoucherSummary voucher, BigDecimal orderAmount) {
        if (voucher.discountType() == DiscountType.PERCENT) {
            BigDecimal percent = voucher.discountValue() == null ? BigDecimal.ZERO : voucher.discountValue();
            BigDecimal discount = orderAmount.multiply(percent).divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN);
            if (voucher.maxDiscount() != null && voucher.maxDiscount().signum() > 0
                    && discount.compareTo(voucher.maxDiscount()) > 0) {
                discount = voucher.maxDiscount();
            }
            return discount;
        }
        if (voucher.discountType() == DiscountType.FIXED) {
            return voucher.discountValue() == null ? BigDecimal.ZERO : voucher.discountValue();
        }
        return BigDecimal.ZERO;
    }

    private List<VoucherSummary> loadActiveVouchers() {
        if (voucherApi == null) {
            return List.of();
        }
        try {
            List<VoucherSummary> vouchers = voucherApi.listActiveVouchers();
            return vouchers == null ? List.of() : vouchers;
        } catch (RuntimeException ex) {
            log.warn("Không tải được danh sách voucher cho voice grounding: {}", ex.getMessage());
            return List.of();
        }
    }

    private String describeDiscount(VoucherSummary voucher, NumberFormat vnd) {
        if (voucher.discountType() == DiscountType.PERCENT) {
            String percent = voucher.discountValue() != null ? voucher.discountValue().stripTrailingZeros().toPlainString() : "0";
            String text = "Giảm " + percent + "%";
            if (voucher.maxDiscount() != null && voucher.maxDiscount().compareTo(BigDecimal.ZERO) > 0) {
                text += " tối đa " + vnd.format(voucher.maxDiscount()) + " VND";
            }
            return text;
        }
        if (voucher.discountType() == DiscountType.FIXED) {
            String amount = voucher.discountValue() != null ? vnd.format(voucher.discountValue()) : "0";
            return "Giảm " + amount + " VND";
        }
        return "Miễn phí vận chuyển";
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
