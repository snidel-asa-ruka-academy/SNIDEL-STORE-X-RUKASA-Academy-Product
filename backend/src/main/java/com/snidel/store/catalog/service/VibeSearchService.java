package com.snidel.store.catalog.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.dto.response.VibeSearchResponse;
import com.snidel.store.catalog.entity.Category;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.entity.ProductImage;
import com.snidel.store.catalog.repository.CategoryRepository;
import com.snidel.store.catalog.repository.ProductImageRepository;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.voice.config.VoiceProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.text.Normalizer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Slf4j
@Service
public class VibeSearchService {

    public static final String MODE_AI_VIBE = "AI_VIBE";
    public static final String MODE_KEYWORD_FALLBACK = "KEYWORD_FALLBACK";

    static final int DEFAULT_LIMIT = 6;
    static final int MAX_LIMIT = 12;
    static final int MAX_QUERY_LENGTH = 240;
    static final int GEMINI_CANDIDATE_POOL = 12;
    static final int GEMINI_MAX_OUTPUT_TOKENS = 700;

    private static final Duration GEMINI_CONNECT_TIMEOUT = Duration.ofSeconds(4);
    private static final Duration GEMINI_READ_TIMEOUT = Duration.ofSeconds(8);

    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_TOKEN = Pattern.compile("[^a-z0-9]+");

    private static final Set<String> STOP_WORDS = Set.of(
            "la", "va", "cho", "mot", "buoi", "khi", "di", "co", "khong", "rat", "nhung",
            "cung", "nay", "do", "voi", "cua", "tren", "duoi", "trong", "ngoai", "lam", "mac",
            "phu", "hop", "goi", "y", "minh", "ban", "can", "muon", "tim", "giup", "a", "nha",
            "nhe", "oi", "nhi", "toi", "de", "den", "tu", "hay", "thi", "ma"
    );

    private static final List<VibeCluster> VIBE_CLUSTERS = List.of(
            new VibeCluster(
                    "Giữ ấm nhẹ",
                    List.of("đà lạt", "lạnh", "gió", "mùa đông", "thu đông"),
                    List.of("outerwear", "cardigan", "coat", "tweed", "boots", "wool",
                            "áo khoác", "áo len", "len", "mùa đông", "thu đông")
            ),
            new VibeCluster(
                    "Sang trọng",
                    List.of("tiệc", "tối", "sang trọng", "hẹn hò", "party", "holiday"),
                    List.of("1201", "dress", "tulle", "lace", "sequin", "pumps",
                            "váy", "ren", "dạ hội", "tiệc", "giày cao gót")
            ),
            new VibeCluster(
                    "Ngọt ngào",
                    List.of("bánh bèo", "ngọt ngào", "pastel", "nơ", "ribbon", "blush"),
                    List.of("ribbon", "bow", "blush", "lace", "pinafore",
                            "nơ", "váy nơ", "áo nơ", "hồng phấn", "pastel", "ren")
            ),
            new VibeCluster(
                    "Thanh lịch",
                    List.of("công sở", "thanh lịch", "tối giản", "minimal", "đi làm"),
                    List.of("trench", "blazer", "skirt", "black", "beige", "mocha",
                            "công sở", "thanh lịch", "tối giản", "chân váy", "đen", "be")
            ),
            new VibeCluster(
                    "Năng động",
                    List.of("dạo phố", "cafe", "năng động", "hàng ngày"),
                    List.of("cardigan", "skort", "bag", "boots",
                            "túi", "túi xách", "chân váy", "dạo phố", "hàng ngày")
            )
    );

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductVariantRepository variantRepository;
    private final ProductImageRepository imageRepository;
    private final VoiceProperties voiceProperties;
    private final RestClient restClient;
    private final JsonMapper jsonMapper;

    @Autowired
    public VibeSearchService(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            ProductVariantRepository variantRepository,
            ProductImageRepository imageRepository,
            VoiceProperties voiceProperties,
            RestClient.Builder restClientBuilder,
            JsonMapper jsonMapper
    ) {
        this(productRepository, categoryRepository, variantRepository, imageRepository,
                voiceProperties, buildRestClient(restClientBuilder), jsonMapper);
    }

    VibeSearchService(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            ProductVariantRepository variantRepository,
            ProductImageRepository imageRepository,
            VoiceProperties voiceProperties,
            RestClient restClient,
            JsonMapper jsonMapper
    ) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.variantRepository = variantRepository;
        this.imageRepository = imageRepository;
        this.voiceProperties = voiceProperties;
        this.restClient = restClient;
        this.jsonMapper = jsonMapper;
    }

    @Transactional(readOnly = true)
    public VibeSearchResponse search(String query, Integer maxResults) {
        String trimmedQuery = query == null ? "" : query.trim();
        if (trimmedQuery.isEmpty()) {
            throw new BadRequestException(
                    "VIBE_QUERY_REQUIRED",
                    "Vui lòng nhập mô tả phong cách hoặc bối cảnh.",
                    "q"
            );
        }
        if (trimmedQuery.length() > MAX_QUERY_LENGTH) {
            throw new BadRequestException(
                    "VIBE_QUERY_TOO_LONG",
                    "Mô tả tìm kiếm tối đa 240 ký tự.",
                    "q"
            );
        }
        int limit = clampLimit(maxResults);

        List<Product> products = productRepository
                .findByStatusAndDeletedAtIsNullOrderByIdAsc(CatalogStatus.ACTIVE);
        if (products == null || products.isEmpty()) {
            return buildFallbackResponse(trimmedQuery, List.of(), limit);
        }

        Map<Long, Category> categoriesById = new HashMap<>();
        List<Category> activeCategories = categoryRepository
                .findByStatusOrderByDisplayOrderAscIdAsc(CatalogStatus.ACTIVE);
        if (activeCategories != null) {
            for (Category category : activeCategories) {
                if (category != null && category.getId() != null) {
                    categoriesById.put(category.getId(), category);
                }
            }
        }

        List<Product> eligible = new ArrayList<>();
        for (Product product : products) {
            if (product != null && product.getId() != null && categoriesById.containsKey(product.getCategoryId())) {
                eligible.add(product);
            }
        }
        if (eligible.isEmpty()) {
            return buildFallbackResponse(trimmedQuery, List.of(), limit);
        }

        List<Long> productIds = eligible.stream().map(Product::getId).toList();
        Map<Long, String> primaryImageByProductId = loadPrimaryImages(productIds);
        Map<Long, Integer> stockByProductId = loadTotalStock(productIds);

        List<ScoredCandidate> scored = score(
                eligible, categoriesById, primaryImageByProductId, stockByProductId, trimmedQuery);

        if (isGeminiConfigured() && !scored.isEmpty()) {
            VibeSearchResponse aiResponse = tryGeminiSearch(trimmedQuery, scored, limit);
            if (aiResponse != null) {
                return aiResponse;
            }
        }
        return buildFallbackResponse(trimmedQuery, scored, limit);
    }

    private static RestClient buildRestClient(RestClient.Builder builder) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(GEMINI_CONNECT_TIMEOUT)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(GEMINI_READ_TIMEOUT);
        return builder.requestFactory(requestFactory).build();
    }

    static int clampLimit(Integer maxResults) {
        if (maxResults == null) {
            return DEFAULT_LIMIT;
        }
        return Math.min(Math.max(maxResults, 1), MAX_LIMIT);
    }

    private Map<Long, String> loadPrimaryImages(List<Long> productIds) {
        Map<Long, String> imagesByProductId = new HashMap<>();
        List<ProductImage> images = imageRepository
                .findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(productIds);
        if (images == null) {
            return imagesByProductId;
        }
        for (ProductImage image : images) {
            if (image != null && image.getProductId() != null) {
                imagesByProductId.putIfAbsent(image.getProductId(), image.getImageUrl());
            }
        }
        return imagesByProductId;
    }

    private Map<Long, Integer> loadTotalStock(List<Long> productIds) {
        Map<Long, Integer> stockByProductId = new HashMap<>();
        List<Object[]> rows = variantRepository.sumStockByProductIds(productIds, CatalogStatus.ACTIVE);
        if (rows == null) {
            return stockByProductId;
        }
        for (Object[] row : rows) {
            if (row == null || row.length < 2 || row[0] == null) {
                continue;
            }
            Long productId = ((Number) row[0]).longValue();
            int stock = row[1] instanceof Number number ? number.intValue() : 0;
            stockByProductId.put(productId, stock);
        }
        return stockByProductId;
    }

    private List<ScoredCandidate> score(
            List<Product> products,
            Map<Long, Category> categoriesById,
            Map<Long, String> primaryImageByProductId,
            Map<Long, Integer> stockByProductId,
            String query
    ) {
        String normalizedQuery = normalize(query);
        List<String> queryTokens = tokens(normalizedQuery);
        Set<String> queryTokenSet = new HashSet<>(queryTokens);
        List<VibeCluster> activeClusters = VIBE_CLUSTERS.stream()
                .filter(cluster -> matchesCluster(cluster, normalizedQuery, queryTokenSet))
                .toList();

        List<ScoredCandidate> candidates = new ArrayList<>();
        for (Product product : products) {
            Category category = categoriesById.get(product.getCategoryId());
            String haystack = normalize(buildHaystack(product, category));
            Set<String> haystackTokens = new HashSet<>(tokens(haystack));

            int clusterScore = 0;
            List<String> tags = new ArrayList<>();
            List<String> matchedKeywords = new ArrayList<>();
            for (VibeCluster cluster : activeClusters) {
                List<String> hits = new ArrayList<>();
                for (String keyword : cluster.keywords()) {
                    if (matchesKeyword(haystack, haystackTokens, keyword)) {
                        hits.add(keyword);
                    }
                }
                if (!hits.isEmpty()) {
                    clusterScore += 30 + Math.min(hits.size() - 1, 2) * 8;
                    tags.add(cluster.tag());
                    matchedKeywords.addAll(hits);
                }
            }

            List<String> overlapTokens = new ArrayList<>();
            for (String token : queryTokens) {
                if (token.length() >= 2 && !STOP_WORDS.contains(token) && haystackTokens.contains(token)) {
                    overlapTokens.add(token);
                }
            }
            int overlapScore = Math.min(30, overlapTokens.size() * 10);
            int rawScore = clusterScore + overlapScore;
            int matchScore = rawScore == 0 ? 0 : Math.min(98, 20 + rawScore);

            int totalStock = stockByProductId.getOrDefault(product.getId(), 0);
            ProductSummaryResponse summary = new ProductSummaryResponse(
                    product.getId(),
                    product.getName(),
                    product.getSlug(),
                    category.getName(),
                    product.getEditionCode(),
                    product.getEditLabel(),
                    product.getBasePrice(),
                    primaryImageByProductId.get(product.getId()),
                    totalStock > 0,
                    totalStock,
                    product.getStatus()
            );
            List<String> vibeTags = tags.isEmpty()
                    ? (category.getName() == null || category.getName().isBlank()
                            ? List.of("Phù hợp")
                            : List.of(category.getName().trim()))
                    : List.copyOf(tags);
            candidates.add(new ScoredCandidate(
                    product,
                    summary,
                    matchScore,
                    buildMatchReason(tags, matchedKeywords, overlapTokens),
                    vibeTags
            ));
        }
        candidates.sort(Comparator
                .comparingInt(ScoredCandidate::score).reversed()
                .thenComparing(candidate -> candidate.summary().id()));
        return candidates;
    }

    private VibeSearchResponse buildFallbackResponse(
            String query,
            List<ScoredCandidate> scored,
            int limit
    ) {
        List<VibeSearchResponse.Item> items = scored.stream()
                .filter(candidate -> candidate.score() > 0)
                .limit(limit)
                .map(candidate -> new VibeSearchResponse.Item(
                        candidate.summary(),
                        candidate.score(),
                        candidate.matchReason(),
                        candidate.vibeTags()
                ))
                .toList();
        String summary = buildFallbackSummary(query, items);
        return new VibeSearchResponse(query, MODE_KEYWORD_FALLBACK, summary, items);
    }

    private static String buildFallbackSummary(String query, List<VibeSearchResponse.Item> items) {
        LinkedHashSet<String> tags = new LinkedHashSet<>();
        for (VibeSearchResponse.Item item : items) {
            tags.addAll(item.vibeTags());
        }
        String snippet = truncate(query, 120);
        if (!tags.isEmpty()) {
            return "Gợi ý " + String.join(", ", tags.stream().limit(3).toList())
                    + " cho \"" + snippet + "\".";
        }
        if (items.isEmpty()) {
            return "Chưa tìm thấy sản phẩm phù hợp với \"" + snippet
                    + "\". Bạn thử mô tả thêm bối cảnh hoặc phong cách nhé.";
        }
        return "Gợi ý sản phẩm phù hợp nhất với \"" + snippet + "\" từ bộ sưu tập SNIDEL.";
    }

    private static String buildMatchReason(
            List<String> tags,
            List<String> matchedKeywords,
            List<String> overlapTokens
    ) {
        StringBuilder reason = new StringBuilder();
        if (!tags.isEmpty()) {
            reason.append("Hợp vibe ").append(String.join(", ", tags));
            if (!matchedKeywords.isEmpty()) {
                reason.append(" nhờ chất liệu/dáng ")
                        .append(String.join(", ", matchedKeywords.stream().limit(3).toList()));
            }
            if (!overlapTokens.isEmpty()) {
                reason.append(", khớp từ khóa ")
                        .append(String.join(", ", overlapTokens.stream().limit(3).toList()));
            }
            reason.append('.');
            return reason.toString();
        }
        if (!overlapTokens.isEmpty()) {
            reason.append("Khớp từ khóa ")
                    .append(String.join(", ", overlapTokens.stream().limit(3).toList()))
                    .append(" trong tên hoặc mô tả sản phẩm.");
            return reason.toString();
        }
        return "Gợi ý từ bộ sưu tập SNIDEL.";
    }

    private boolean isGeminiConfigured() {
        return voiceProperties != null && voiceProperties.llmConfigured();
    }

    private VibeSearchResponse tryGeminiSearch(String query, List<ScoredCandidate> scored, int limit) {
        try {
            List<ScoredCandidate> pool = scored.stream().limit(GEMINI_CANDIDATE_POOL).toList();
            Map<String, Object> requestBody = buildGeminiRequestBody(query, pool);
            String responseBody = restClient.post()
                    .uri(buildGeminiUrl())
                    .header("x-goog-api-key", voiceProperties.llm().geminiApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);
            String rawText = extractGeminiText(responseBody);
            if (rawText == null || rawText.isBlank()) {
                return null;
            }
            return parseGeminiResponse(query, rawText, scored, limit);
        } catch (RuntimeException ex) {
            log.warn("Vibe search Gemini rerank thất bại, dùng keyword fallback: {}", ex.getMessage());
            return null;
        }
    }

    private VibeSearchResponse parseGeminiResponse(
            String query,
            String rawText,
            List<ScoredCandidate> scored,
            int limit
    ) {
        JsonNode root = jsonMapper.readTree(rawText);
        if (root == null || !root.isObject()) {
            return null;
        }
        JsonNode itemsNode = root.get("items");
        if (itemsNode == null || !itemsNode.isArray()) {
            return null;
        }
        Map<String, ScoredCandidate> bySlug = new LinkedHashMap<>();
        for (ScoredCandidate candidate : scored) {
            String slug = candidate.summary().slug();
            if (slug != null) {
                bySlug.putIfAbsent(slug, candidate);
            }
        }

        List<VibeSearchResponse.Item> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (JsonNode node : itemsNode) {
            if (node == null || !node.isObject()) {
                continue;
            }
            String slug = textOrNull(node.get("slug"));
            if (slug == null || !seen.add(slug)) {
                continue;
            }
            ScoredCandidate candidate = bySlug.get(slug);
            if (candidate == null) {
                continue;
            }
            Integer rawScore = intOrNull(node.get("matchScore"));
            int matchScore = rawScore == null
                    ? candidate.score()
                    : Math.max(0, Math.min(100, rawScore));
            String matchReason = textOrNull(node.get("matchReason"));
            if (matchReason == null) {
                matchReason = candidate.matchReason();
            }
            List<String> vibeTags = stringList(node.get("vibeTags"));
            if (vibeTags.isEmpty()) {
                vibeTags = candidate.vibeTags();
            }
            items.add(new VibeSearchResponse.Item(candidate.summary(), matchScore, matchReason, vibeTags));
            if (items.size() >= limit) {
                break;
            }
        }
        if (items.isEmpty()) {
            return null;
        }
        String summary = textOrNull(root.get("summary"));
        if (summary == null) {
            summary = buildFallbackSummary(query, items);
        }
        return new VibeSearchResponse(query, MODE_AI_VIBE, summary, items);
    }

    Map<String, Object> buildGeminiRequestBody(String query, List<ScoredCandidate> pool) {
        Map<String, Object> body = new LinkedHashMap<>();

        Map<String, Object> systemText = new LinkedHashMap<>();
        systemText.put("text", buildVibeSystemPrompt());
        Map<String, Object> systemInstruction = new LinkedHashMap<>();
        systemInstruction.put("parts", List.of(systemText));
        body.put("system_instruction", systemInstruction);

        StringBuilder prompt = new StringBuilder();
        prompt.append("Yêu cầu của khách: ").append(query).append("\n\n");
        prompt.append("Danh sách sản phẩm ứng viên (chỉ được chọn slug chính xác trong danh sách):\n");
        for (ScoredCandidate candidate : pool) {
            ProductSummaryResponse summary = candidate.summary();
            prompt.append("- slug: ").append(summary.slug())
                    .append(" | tên: ").append(safe(summary.name()))
                    .append(" | danh mục: ").append(safe(summary.categoryName()));
            if (summary.editionCode() != null && !summary.editionCode().isBlank()) {
                prompt.append(" | edition: ").append(summary.editionCode().trim());
            }
            String description = candidate.product().getDescription();
            if (description != null && !description.isBlank()) {
                prompt.append(" | mô tả: ").append(truncate(description.trim(), 160));
            }
            String stylingNote = candidate.product().getStylingNote();
            if (stylingNote != null && !stylingNote.isBlank()) {
                prompt.append(" | styling: ").append(truncate(stylingNote.trim(), 120));
            }
            prompt.append('\n');
        }
        Map<String, Object> textPart = new LinkedHashMap<>();
        textPart.put("text", prompt.toString());
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("role", "user");
        content.put("parts", List.of(textPart));
        body.put("contents", List.of(content));

        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("maxOutputTokens", GEMINI_MAX_OUTPUT_TOKENS);
        generationConfig.put("temperature", 0.2);
        generationConfig.put("responseMimeType", "application/json");
        generationConfig.put("responseSchema", buildGeminiResponseSchema());
        body.put("generationConfig", generationConfig);
        return body;
    }

    static String buildVibeSystemPrompt() {
        return "Bạn là stylist mua sắm của SNIDEL x ASA & RUKA Store. "
                + "Nhiệm vụ: đọc mô tả phong cách/bối cảnh bằng tiếng Việt của khách, "
                + "chọn và xếp hạng các sản phẩm phù hợp nhất CHỈ từ danh sách ứng viên được cung cấp. "
                + "Tuyệt đối không bịa slug, không thêm sản phẩm ngoài danh sách. "
                + "Trả về JSON đúng schema gồm summary và items. "
                + "summary: 1-2 câu tiếng Việt có dấu, tóm tắt hướng phối đồ theo vibe khách mô tả. "
                + "items: 1 đến " + MAX_LIMIT + " sản phẩm, mỗi mục gồm slug chính xác, "
                + "matchScore là số nguyên 0-100, matchReason ngắn gọn bằng tiếng Việt nêu lý do phù hợp, "
                + "vibeTags gồm 2-4 nhãn phong cách ngắn bằng tiếng Việt. "
                + "Không dùng Markdown, không emoji, không nhắc tới việc bạn là AI.";
    }

    static Map<String, Object> buildGeminiResponseSchema() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "OBJECT");
        List<String> fields = List.of("summary", "items");
        schema.put("required", fields);
        schema.put("propertyOrdering", fields);

        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("summary", describedProperty(typeProperty("STRING"),
                "1-2 câu tiếng Việt có dấu tóm tắt hướng phối đồ theo vibe khách mô tả."));

        Map<String, Object> itemSchema = new LinkedHashMap<>();
        itemSchema.put("type", "OBJECT");
        List<String> itemFields = List.of("slug", "matchScore", "matchReason", "vibeTags");
        itemSchema.put("required", itemFields);
        itemSchema.put("propertyOrdering", itemFields);

        Map<String, Object> itemProperties = new LinkedHashMap<>();
        itemProperties.put("slug", describedProperty(typeProperty("STRING"),
                "Slug sản phẩm chính xác từ danh sách ứng viên."));
        itemProperties.put("matchScore", describedProperty(typeProperty("INTEGER"),
                "Điểm phù hợp 0-100, càng cao càng hợp với vibe khách mô tả."));
        itemProperties.put("matchReason", describedProperty(typeProperty("STRING"),
                "Một câu ngắn bằng tiếng Việt nêu lý do sản phẩm hợp với vibe."));
        Map<String, Object> vibeTags = new LinkedHashMap<>();
        vibeTags.put("type", "ARRAY");
        vibeTags.put("items", typeProperty("STRING"));
        itemProperties.put("vibeTags", describedProperty(vibeTags,
                "2-4 nhãn phong cách ngắn bằng tiếng Việt, ví dụ Thanh lịch, Giữ ấm nhẹ."));
        itemSchema.put("properties", itemProperties);

        Map<String, Object> itemsProperty = new LinkedHashMap<>();
        itemsProperty.put("type", "ARRAY");
        itemsProperty.put("items", itemSchema);
        properties.put("items", describedProperty(itemsProperty,
                "Danh sách sản phẩm phù hợp nhất, xếp hạng từ phù hợp nhất tới kém hơn."));
        schema.put("properties", properties);
        return schema;
    }

    private static Map<String, Object> typeProperty(String type) {
        Map<String, Object> property = new LinkedHashMap<>();
        property.put("type", type);
        return property;
    }

    private static Map<String, Object> describedProperty(Map<String, Object> property, String description) {
        property.put("description", description);
        return property;
    }

    String buildGeminiUrl() {
        VoiceProperties.Llm llm = voiceProperties.llm();
        String base = llm.baseUrl() == null || llm.baseUrl().isBlank()
                ? "https://generativelanguage.googleapis.com/v1beta"
                : llm.baseUrl().trim();
        String model = llm.model() == null || llm.model().isBlank()
                ? "gemini-3.5-flash-lite"
                : llm.model().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/models/" + model + ":generateContent";
    }

    private String extractGeminiText(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return null;
        }
        try {
            JsonNode root = jsonMapper.readTree(responseBody);
            JsonNode candidates = root.get("candidates");
            if (candidates == null || !candidates.isArray() || candidates.isEmpty()) {
                return null;
            }
            JsonNode parts = candidates.get(0).path("content").path("parts");
            if (!parts.isArray()) {
                return null;
            }
            StringBuilder builder = new StringBuilder();
            for (JsonNode part : parts) {
                JsonNode textNode = part.get("text");
                if (textNode != null && !textNode.isNull()) {
                    String text = textNode.asString();
                    if (text != null && !text.isBlank()) {
                        if (!builder.isEmpty()) {
                            builder.append(' ');
                        }
                        builder.append(text.trim());
                    }
                }
            }
            return builder.isEmpty() ? null : builder.toString();
        } catch (RuntimeException ex) {
            log.warn("Không đọc được phản hồi Gemini cho vibe search: {}", ex.getMessage());
            return null;
        }
    }

    private static String buildHaystack(Product product, Category category) {
        StringBuilder haystack = new StringBuilder();
        appendText(haystack, product.getName());
        appendText(haystack, product.getSlug());
        appendText(haystack, product.getEditionCode());
        appendText(haystack, product.getDescription());
        appendText(haystack, product.getStylingNote());
        if (category != null) {
            appendText(haystack, category.getName());
            appendText(haystack, category.getSlug());
        }
        return haystack.toString();
    }

    private static void appendText(StringBuilder builder, String value) {
        if (value != null && !value.isBlank()) {
            builder.append(' ').append(value.trim());
        }
    }

    private static boolean matchesCluster(
            VibeCluster cluster,
            String normalizedQuery,
            Set<String> queryTokens
    ) {
        for (String trigger : cluster.triggers()) {
            String normalizedTrigger = normalize(trigger);
            if (normalizedTrigger.isEmpty()) {
                continue;
            }
            if (normalizedTrigger.contains(" ")) {
                if (normalizedQuery.contains(normalizedTrigger)) {
                    return true;
                }
            } else if (queryTokens.contains(normalizedTrigger)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesKeyword(String haystack, Set<String> haystackTokens, String keyword) {
        String normalizedKeyword = normalize(keyword);
        if (normalizedKeyword.isEmpty()) {
            return false;
        }
        if (normalizedKeyword.contains(" ")) {
            return haystack.contains(normalizedKeyword);
        }
        return haystackTokens.contains(normalizedKeyword);
    }

    static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD);
        String stripped = DIACRITICS.matcher(decomposed).replaceAll("");
        return stripped.toLowerCase(Locale.ROOT).replace('đ', 'd');
    }

    private static List<String> tokens(String normalizedText) {
        if (normalizedText == null || normalizedText.isBlank()) {
            return List.of();
        }
        String[] parts = NON_TOKEN.split(normalizedText);
        List<String> result = new ArrayList<>();
        for (String part : parts) {
            if (part != null && !part.isEmpty()) {
                result.add(part);
            }
        }
        return result;
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() <= maxLength) {
            return trimmed;
        }
        return trimmed.substring(0, maxLength).trim() + "…";
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "" : value.trim();
    }

    private static String textOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asString(null);
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static Integer intOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.asInt();
        }
        String text = node.asString(null);
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static List<String> stringList(JsonNode node) {
        if (node == null || node.isNull() || !node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            if (item != null && !item.isNull()) {
                String value = item.asString(null);
                if (value != null && !value.isBlank()) {
                    values.add(value.trim());
                }
            }
        }
        return values;
    }

    private record VibeCluster(String tag, List<String> triggers, List<String> keywords) {
    }

    private record ScoredCandidate(
            Product product,
            ProductSummaryResponse summary,
            int score,
            String matchReason,
            List<String> vibeTags
    ) {
    }
}
