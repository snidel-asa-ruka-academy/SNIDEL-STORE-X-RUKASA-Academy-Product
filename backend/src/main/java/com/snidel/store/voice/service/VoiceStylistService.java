package com.snidel.store.voice.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.dto.response.ProductVariantResponse;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.OrderItem;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.voice.client.ElevenLabsTtsClient;
import com.snidel.store.voice.client.GeminiLlmClient;
import com.snidel.store.voice.client.SttFallbackOrchestrator;
import com.snidel.store.voice.dto.VoiceAction;
import com.snidel.store.voice.dto.VoiceComparisonCard;
import com.snidel.store.voice.dto.VoiceHistoryMessage;
import com.snidel.store.voice.dto.VoiceOutfitCard;
import com.snidel.store.shared.exception.AppException;
import com.snidel.store.voice.dto.VoiceProductCard;
import com.snidel.store.voice.util.SentenceChunker;
import com.snidel.store.voice.util.TtsTextSanitizer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
public class VoiceStylistService {

    private static final int MAX_RECOMMENDED = 6;
    private static final int MAX_OUTFIT_ITEMS = 4;
    private static final int MAX_COMPARISON_ITEMS = 4;
    private static final int MAX_RECENT_SLUGS = 6;
    private static final int MAX_PURCHASED_ITEMS = 3;
    private static final int RECENT_ORDER_FETCH_LIMIT = 5;
    private static final Set<OrderStatus> EXCLUDED_ORDER_STATUSES = Set.of(
            OrderStatus.CANCELLED,
            OrderStatus.REJECTED,
            OrderStatus.DELIVERY_FAILED
    );

    private final SttFallbackOrchestrator sttOrchestrator;
    private final GeminiLlmClient llmClient;
    private final ElevenLabsTtsClient ttsClient;
    private final VoiceCatalogContextService catalogContextService;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final IdentityApi identityApi;

    @Autowired
    public VoiceStylistService(
            SttFallbackOrchestrator sttOrchestrator,
            GeminiLlmClient llmClient,
            ElevenLabsTtsClient ttsClient,
            VoiceCatalogContextService catalogContextService,
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            IdentityApi identityApi
    ) {
        this.sttOrchestrator = sttOrchestrator;
        this.llmClient = llmClient;
        this.ttsClient = ttsClient;
        this.catalogContextService = catalogContextService;
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.identityApi = identityApi;
    }

    public VoiceStylistService(
            SttFallbackOrchestrator sttOrchestrator,
            GeminiLlmClient llmClient,
            ElevenLabsTtsClient ttsClient,
            VoiceCatalogContextService catalogContextService
    ) {
        this(sttOrchestrator, llmClient, ttsClient, catalogContextService, null, null, null);
    }

    public VoiceTurnResult processAudio(byte[] audioBytes, String contentType,
                                        List<VoiceHistoryMessage> history, String editionCode) {
        return processAudio(audioBytes, contentType, history, editionCode, null);
    }

    public VoiceTurnResult processAudio(byte[] audioBytes, String contentType,
                                        List<VoiceHistoryMessage> history, String editionCode,
                                        String firebaseUid) {
        return processAudio(audioBytes, contentType, history, editionCode, firebaseUid, List.of());
    }

    public VoiceTurnResult processAudio(byte[] audioBytes, String contentType,
                                        List<VoiceHistoryMessage> history, String editionCode,
                                        String firebaseUid, List<String> recentSlugs) {
        SttFallbackOrchestrator.SttResult stt = sttOrchestrator.transcribe(audioBytes, contentType);
        return processTurn(stt.text(), history, editionCode, stt.provider(), firebaseUid, recentSlugs);
    }

    public VoiceTurnResult processText(String userText, List<VoiceHistoryMessage> history, String editionCode) {
        return processText(userText, history, editionCode, null);
    }

    public VoiceTurnResult processText(String userText, List<VoiceHistoryMessage> history, String editionCode,
                                       String firebaseUid) {
        return processTurn(userText, history, editionCode, null, firebaseUid, List.of());
    }

    public VoiceTurnResult processText(String userText, List<VoiceHistoryMessage> history, String editionCode,
                                       String firebaseUid, List<String> recentSlugs) {
        return processTurn(userText, history, editionCode, null, firebaseUid, recentSlugs);
    }

    public void streamChat(
            String userText,
            List<VoiceHistoryMessage> history,
            String editionCode,
            String firebaseUid,
            List<String> recentSlugs,
            boolean includeAudio,
            SseEmitter emitter
    ) {
        long startNanos = System.nanoTime();
        Thread.ofVirtual().name("voice-stream").start(() -> {
            boolean[] aborted = {false};
            try {
                VoiceCatalogContextService.CatalogSnapshot snapshot =
                        catalogContextService.buildCatalogSnapshot(editionCode);
                AuthenticatedUser user = resolveActiveUser(firebaseUid);
                String promptContext = snapshot.promptContext()
                        + buildPurchaseHistoryContext(user)
                        + buildRecentOrderStatusContext(user)
                        + buildRecentSlugsContext(recentSlugs, snapshot);

                send(emitter, aborted, "transcript", Map.of("text", userText));

                SentenceChunker chunker = new SentenceChunker();
                StringBuilder fullText = new StringBuilder();
                int[] sentenceCount = {0};
                long[] firstChunkMs = {-1};
                llmClient.streamPlainTextReply(userText, history, promptContext, delta -> {
                    if (aborted[0]) {
                        return;
                    }
                    fullText.append(delta);
                    for (String sentence : chunker.append(delta)) {
                        emitSentence(emitter, aborted, sentenceCount, firstChunkMs, startNanos,
                                sentence, includeAudio);
                    }
                });
                String tail = chunker.flush();
                if (tail != null && !aborted[0]) {
                    emitSentence(emitter, aborted, sentenceCount, firstChunkMs, startNanos,
                            tail, includeAudio);
                }
                Map<String, Object> done = new LinkedHashMap<>();
                done.put("fullText", fullText.toString().trim());
                done.put("sentenceCount", sentenceCount[0]);
                done.put("firstChunkMs", firstChunkMs[0] < 0 ? 0L : firstChunkMs[0]);
                send(emitter, aborted, "done", done);
                completeQuietly(emitter);
            } catch (AppException ex) {
                if (!aborted[0]) {
                    emitError(emitter, aborted, ex.getCode(), ex.getMessage());
                }
            } catch (RuntimeException ex) {
                if (!aborted[0]) {
                    log.warn("Voice stream lỗi: {}", ex.getMessage());
                    emitError(emitter, aborted, "LLM_UNAVAILABLE",
                            "Trợ lý đang tạm thời bận. Vui lòng thử lại sau.");
                }
            }
        });
    }

    private void emitSentence(
            SseEmitter emitter,
            boolean[] aborted,
            int[] sentenceCount,
            long[] firstChunkMs,
            long startNanos,
            String rawSentence,
            boolean includeAudio
    ) {
        String text = rawSentence == null ? "" : rawSentence.trim();
        if (text.isEmpty()) {
            return;
        }
        int index = sentenceCount[0]++;
        if (firstChunkMs[0] < 0) {
            firstChunkMs[0] = (System.nanoTime() - startNanos) / 1_000_000;
        }
        send(emitter, aborted, "sentence", Map.of("index", index, "text", text));
        if (!includeAudio || aborted[0] || !ttsClient.isConfigured()) {
            return;
        }
        String spoken = TtsTextSanitizer.sanitizeForTts(text);
        if (spoken.isEmpty()) {
            return;
        }
        try {
            StreamingResponseBody body = ttsClient.synthesize(spoken);
            if (body == null) {
                return;
            }
            ByteArrayOutputStream audio = new ByteArrayOutputStream();
            body.writeTo(audio);
            if (audio.size() > 0) {
                send(emitter, aborted, "audio", Map.of(
                        "index", index,
                        "mimeType", "audio/mpeg",
                        "base64", Base64.getEncoder().encodeToString(audio.toByteArray())));
            }
        } catch (Exception ex) {
            log.warn("TTS câu {} lỗi, bỏ qua audio: {}", index, ex.getMessage());
        }
    }

    private void emitError(SseEmitter emitter, boolean[] aborted, String code, String message) {
        if (!aborted[0]) {
            try {
                send(emitter, aborted, "error", Map.of(
                        "code", code == null ? "LLM_UNAVAILABLE" : code,
                        "message", message == null ? "" : message));
            } catch (RuntimeException ignored) {
                // client already gone
            }
        }
        completeQuietly(emitter);
    }

    private static void send(SseEmitter emitter, boolean[] aborted, String event, Object data) {
        if (aborted[0]) {
            return;
        }
        try {
            emitter.send(SseEmitter.event()
                    .name(event)
                    .data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException ex) {
            aborted[0] = true;
            throw new UncheckedIOException(new IOException("SSE client disconnected", ex));
        }
    }

    private static void completeQuietly(SseEmitter emitter) {
        try {
            emitter.complete();
        } catch (RuntimeException ignored) {
            // already completed or timed out
        }
    }

    public VoiceTurnResult processImage(
            byte[] imageBytes,
            String imageContentType,
            String question,
            String editionCode,
            String firebaseUid
    ) {
        VoiceCatalogContextService.CatalogSnapshot snapshot = catalogContextService.buildCatalogSnapshot(editionCode);
        AuthenticatedUser user = resolveActiveUser(firebaseUid);
        String promptContext = snapshot.promptContext()
                + buildPurchaseHistoryContext(user)
                + buildRecentOrderStatusContext(user);
        GeminiLlmClient.LlmVoiceResult llmResult = llmClient.chatStructuredImage(
                imageBytes, imageContentType, question, List.of(), editionCode, promptContext);
        String sanitizedReply = TtsTextSanitizer.sanitizeForTts(llmResult.reply());

        List<VoiceProductCard> products = resolveRecommendedProducts(llmResult, snapshot, sanitizedReply);
        VoiceAction action = resolveAction(llmResult.action(), snapshot);
        products = ensureActionProductIncluded(products, action, snapshot);
        VoiceOutfitCard outfit = resolveOutfit(llmResult, snapshot);
        VoiceComparisonCard comparison = resolveComparison(llmResult, snapshot);
        return new VoiceTurnResult(question, sanitizedReply, null, null, products, action, outfit, comparison);
    }

    private VoiceTurnResult processTurn(
            String userText,
            List<VoiceHistoryMessage> history,
            String editionCode,
            String sttProvider,
            String firebaseUid,
            List<String> recentSlugs
    ) {
        VoiceCatalogContextService.CatalogSnapshot snapshot = catalogContextService.buildCatalogSnapshot(editionCode);
        AuthenticatedUser user = resolveActiveUser(firebaseUid);
        String promptContext = snapshot.promptContext()
                + buildPurchaseHistoryContext(user)
                + buildRecentOrderStatusContext(user)
                + buildRecentSlugsContext(recentSlugs, snapshot);
        GeminiLlmClient.LlmVoiceResult llmResult = llmClient.chatStructured(
                userText, history, editionCode, promptContext);
        String sanitizedReply = TtsTextSanitizer.sanitizeForTts(llmResult.reply());
        StreamingResponseBody body = ttsClient.synthesize(sanitizedReply);

        List<VoiceProductCard> products = resolveRecommendedProducts(llmResult, snapshot, sanitizedReply);
        VoiceAction action = resolveAction(llmResult.action(), snapshot);
        products = ensureActionProductIncluded(products, action, snapshot);
        VoiceOutfitCard outfit = resolveOutfit(llmResult, snapshot);
        VoiceComparisonCard comparison = resolveComparison(llmResult, snapshot);
        return new VoiceTurnResult(userText, sanitizedReply, sttProvider, body, products, action, outfit, comparison);
    }

    private String buildRecentSlugsContext(
            List<String> recentSlugs,
            VoiceCatalogContextService.CatalogSnapshot snapshot
    ) {
        if (recentSlugs == null || recentSlugs.isEmpty()
                || snapshot == null || snapshot.productsBySlug() == null || snapshot.productsBySlug().isEmpty()) {
            return "";
        }
        Map<String, ProductSummaryResponse> productsBySlug = snapshot.productsBySlug();
        List<String> summaries = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String rawSlug : recentSlugs) {
            String slug = trimToNull(rawSlug);
            if (slug == null || !seen.add(slug)) {
                continue;
            }
            ProductSummaryResponse product = productsBySlug.get(slug);
            if (product == null || product.status() != CatalogStatus.ACTIVE) {
                continue;
            }
            StringBuilder summary = new StringBuilder(safeName(product.name()));
            if (product.categoryName() != null && !product.categoryName().isBlank()) {
                summary.append(" (").append(product.categoryName().trim());
                if (product.editionCode() != null && !product.editionCode().isBlank()) {
                    summary.append(", edition ").append(product.editionCode().trim());
                }
                summary.append(")");
            } else if (product.editionCode() != null && !product.editionCode().isBlank()) {
                summary.append(" (edition ").append(product.editionCode().trim()).append(")");
            }
            if (product.basePrice() != null) {
                summary.append(" giá ").append(product.basePrice().stripTrailingZeros().toPlainString()).append(" VND");
            }
            summary.append(product.inStock() ? ", còn hàng" : ", hết hàng");
            summaries.add(summary.toString());
            if (summaries.size() >= MAX_RECENT_SLUGS) {
                break;
            }
        }
        if (summaries.isEmpty()) {
            return "";
        }
        return "\n\nSản phẩm khách vừa xem gần đây (dùng để so sánh thông minh khi khách hỏi, chỉ nhắc tới sản phẩm có trong danh sách): "
                + String.join("; ", summaries) + ".";
    }

    private VoiceComparisonCard resolveComparison(
            GeminiLlmClient.LlmVoiceResult llmResult,
            VoiceCatalogContextService.CatalogSnapshot snapshot
    ) {
        GeminiLlmClient.ComparisonIntent intent = llmResult == null ? null : llmResult.comparison();
        if (intent == null || intent.items() == null || intent.items().isEmpty()) {
            return null;
        }
        Map<String, ProductSummaryResponse> productsBySlug = snapshot.productsBySlug();
        if (productsBySlug == null || productsBySlug.isEmpty()) {
            return null;
        }
        List<VoiceComparisonCard.Item> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (GeminiLlmClient.ComparisonItem candidate : intent.items()) {
            if (candidate == null) {
                continue;
            }
            String slug = trimToNull(candidate.slug());
            if (slug == null || !seen.add(slug)) {
                continue;
            }
            ProductSummaryResponse product = productsBySlug.get(slug);
            if (product == null || product.status() != CatalogStatus.ACTIVE) {
                continue;
            }
            items.add(new VoiceComparisonCard.Item(
                    product.id(),
                    product.slug(),
                    product.name(),
                    product.basePrice(),
                    product.editionCode(),
                    product.categoryName(),
                    product.inStock(),
                    trimToNull(candidate.highlight())
            ));
            if (items.size() >= MAX_COMPARISON_ITEMS) {
                break;
            }
        }
        if (items.size() < 2) {
            return null;
        }
        String title = trimToNull(intent.title());
        if (title == null) {
            title = "So sánh sản phẩm SNIDEL";
        }
        return new VoiceComparisonCard(title, items);
    }

    private static String safeName(String name) {
        return name == null || name.isBlank() ? "Sản phẩm SNIDEL" : name.trim();
    }

    private AuthenticatedUser resolveActiveUser(String firebaseUid) {
        if (firebaseUid == null || firebaseUid.isBlank() || identityApi == null) {
            return null;
        }
        try {
            return identityApi.requireActiveUser(firebaseUid.trim());
        } catch (RuntimeException ex) {
            log.warn("Không xác định được người dùng cho voice: {}", ex.getMessage());
            return null;
        }
    }

    private String buildRecentOrderStatusContext(AuthenticatedUser user) {
        if (user == null || user.id() == null || catalogContextService == null) {
            return "";
        }
        return catalogContextService.buildRecentOrderStatusContext(user.id());
    }

    private String buildPurchaseHistoryContext(AuthenticatedUser user) {
        if (user == null || user.id() == null
                || orderRepository == null || orderItemRepository == null) {
            return "";
        }
        try {
            Page<Order> recentOrders = orderRepository.findByUserIdOrderByCreatedAtDesc(
                    user.id(), PageRequest.of(0, RECENT_ORDER_FETCH_LIMIT));
            if (recentOrders == null || recentOrders.isEmpty() || recentOrders.getContent() == null) {
                return "";
            }
            List<Order> visibleOrders = new ArrayList<>();
            for (Order order : recentOrders.getContent()) {
                if (order == null || order.getId() == null) {
                    continue;
                }
                if (order.getStatus() != null && EXCLUDED_ORDER_STATUSES.contains(order.getStatus())) {
                    continue;
                }
                visibleOrders.add(order);
            }
            if (visibleOrders.isEmpty()) {
                return "";
            }
            List<Long> orderIds = visibleOrders.stream().map(Order::getId).toList();
            List<OrderItem> allItems = orderItemRepository.findByOrderIdIn(orderIds);
            if (allItems == null || allItems.isEmpty()) {
                return "";
            }
            Map<Long, List<OrderItem>> itemsByOrderId = new LinkedHashMap<>();
            for (OrderItem item : allItems) {
                if (item == null || item.getOrderId() == null) {
                    continue;
                }
                itemsByOrderId.computeIfAbsent(item.getOrderId(), ignored -> new ArrayList<>()).add(item);
            }

            List<String> summaries = new ArrayList<>();
            for (Order order : visibleOrders) {
                List<OrderItem> orderItems = itemsByOrderId.get(order.getId());
                if (orderItems == null || orderItems.isEmpty()) {
                    continue;
                }
                orderItems.sort(Comparator.comparing(
                        OrderItem::getId, Comparator.nullsLast(Comparator.naturalOrder())));
                for (OrderItem item : orderItems) {
                    String summary = formatPurchasedItem(item);
                    if (summary != null) {
                        summaries.add(summary);
                        if (summaries.size() >= MAX_PURCHASED_ITEMS) {
                            break;
                        }
                    }
                }
                if (summaries.size() >= MAX_PURCHASED_ITEMS) {
                    break;
                }
            }
            if (summaries.isEmpty()) {
                return "";
            }
            return "\n\nLịch sử mua hàng gần nhất của khách (chỉ tham khảo gu và size, "
                    + "tuyệt đối không nhắc hay suy diễn thông tin cá nhân, đơn hàng, email, số điện thoại hay địa chỉ): "
                    + String.join("; ", summaries) + ".";
        } catch (RuntimeException ex) {
            log.warn("Không tải được lịch sử mua hàng cho voice: {}", ex.getMessage());
            return "";
        }
    }

    private static String formatPurchasedItem(OrderItem item) {
        if (item == null) {
            return null;
        }
        String name = trimToNull(item.getProductNameSnapshot());
        if (name == null) {
            return null;
        }
        String color = trimToNull(item.getColorSnapshot());
        String size = trimToNull(item.getSizeSnapshot());
        if (color == null && size == null) {
            return name;
        }
        StringBuilder builder = new StringBuilder(name).append(" (");
        if (color != null) {
            builder.append(color);
        }
        if (color != null && size != null) {
            builder.append(", ");
        }
        if (size != null) {
            builder.append(size);
        }
        return builder.append(")").toString();
    }

    private List<VoiceProductCard> resolveRecommendedProducts(
            GeminiLlmClient.LlmVoiceResult llmResult,
            VoiceCatalogContextService.CatalogSnapshot snapshot,
            String sanitizedReply
    ) {
        Map<String, ProductSummaryResponse> productsBySlug = snapshot.productsBySlug();
        if (productsBySlug == null || productsBySlug.isEmpty()) {
            return List.of();
        }
        List<VoiceProductCard> cards = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (llmResult.recommendedSlugs() != null) {
            for (String slug : llmResult.recommendedSlugs()) {
                if (slug == null || slug.isBlank()) {
                    continue;
                }
                String key = slug.trim();
                if (!seen.add(key)) {
                    continue;
                }
                ProductSummaryResponse product = productsBySlug.get(key);
                if (product != null && product.status() == CatalogStatus.ACTIVE) {
                    cards.add(VoiceProductCard.from(product));
                    if (cards.size() >= MAX_RECOMMENDED) {
                        return List.copyOf(cards);
                    }
                }
            }
        }
        if (!cards.isEmpty()) {
            return List.copyOf(cards);
        }
        if (sanitizedReply == null || sanitizedReply.isBlank()) {
            return List.of();
        }
        String replyLower = sanitizedReply.toLowerCase(Locale.ROOT);
        for (ProductSummaryResponse product : productsBySlug.values()) {
            if (product == null || product.status() != CatalogStatus.ACTIVE) {
                continue;
            }
            String name = product.name();
            if (name == null || name.isBlank()) {
                continue;
            }
            if (replyLower.contains(name.trim().toLowerCase(Locale.ROOT))) {
                cards.add(VoiceProductCard.from(product));
                if (cards.size() >= MAX_RECOMMENDED) {
                    break;
                }
            }
        }
        return List.copyOf(cards);
    }

    private VoiceAction resolveAction(
            GeminiLlmClient.VoiceActionIntent intent,
            VoiceCatalogContextService.CatalogSnapshot snapshot
    ) {
        if (intent == null || intent.type() == null || intent.type().isBlank()) {
            return null;
        }
        String type = intent.type().trim().toUpperCase(Locale.ROOT);
        if ("FILTER_CATALOG".equals(type)) {
            BigDecimal maxPrice = intent.maxPrice();
            if (maxPrice != null && maxPrice.signum() <= 0) {
                maxPrice = null;
            }
            return VoiceAction.filterCatalog(
                    trimToNull(intent.editionCode()),
                    trimToNull(intent.categorySlug()),
                    maxPrice,
                    trimToNull(intent.size()),
                    trimToNull(intent.sort()),
                    trimToNull(intent.searchQuery())
            );
        }
        if (intent.slug() == null || intent.slug().isBlank()) {
            return null;
        }
        Map<String, ProductSummaryResponse> productsBySlug = snapshot.productsBySlug();
        if (productsBySlug == null) {
            return null;
        }
        ProductSummaryResponse product = productsBySlug.get(intent.slug().trim());
        if (product == null || product.status() != CatalogStatus.ACTIVE) {
            return null;
        }
        if ("OPEN_PRODUCT".equals(type)) {
            return VoiceAction.openProduct(product);
        }
        if (!"ADD_TO_CART".equals(type)) {
            return null;
        }
        List<ProductVariantResponse> variants = snapshot.variantsBySlug() == null
                ? List.of()
                : snapshot.variantsBySlug().getOrDefault(intent.slug().trim(), List.of());
        ProductVariantResponse resolved = resolveInStockVariant(intent, variants);
        if (resolved == null) {
            return VoiceAction.openProduct(product);
        }
        int requested = intent.quantity() == null ? 1 : intent.quantity();
        return VoiceAction.addToCart(product, resolved, requested);
    }

    private VoiceOutfitCard resolveOutfit(
            GeminiLlmClient.LlmVoiceResult llmResult,
            VoiceCatalogContextService.CatalogSnapshot snapshot
    ) {
        GeminiLlmClient.OutfitIntent intent = llmResult == null ? null : llmResult.outfit();
        if (intent == null || intent.slugs() == null || intent.slugs().isEmpty()) {
            return null;
        }
        Map<String, ProductSummaryResponse> productsBySlug = snapshot.productsBySlug();
        if (productsBySlug == null || productsBySlug.isEmpty()) {
            return null;
        }
        String preferredSize = trimToNull(intent.recommendedSize());
        if (preferredSize == null) {
            preferredSize = trimToNull(llmResult.recommendedSize());
        }
        Map<String, List<ProductVariantResponse>> variantsBySlug = snapshot.variantsBySlug();

        List<String> validSlugs = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String rawSlug : intent.slugs()) {
            String slug = trimToNull(rawSlug);
            if (slug == null || !seen.add(slug)) {
                continue;
            }
            ProductSummaryResponse product = productsBySlug.get(slug);
            if (product == null || product.status() != CatalogStatus.ACTIVE) {
                continue;
            }
            validSlugs.add(slug);
            if (validSlugs.size() >= MAX_OUTFIT_ITEMS) {
                break;
            }
        }
        if (validSlugs.size() < 2) {
            return null;
        }

        List<VoiceOutfitCard.Item> items = new ArrayList<>();
        for (String slug : validSlugs) {
            ProductSummaryResponse product = productsBySlug.get(slug);
            List<ProductVariantResponse> rawVariants = variantsBySlug == null
                    ? List.of()
                    : variantsBySlug.getOrDefault(slug, List.of());
            List<VoiceOutfitCard.Variant> variants = new ArrayList<>();
            for (ProductVariantResponse variant : rawVariants) {
                if (variant == null || variant.status() != CatalogStatus.ACTIVE || variant.stock() <= 0) {
                    continue;
                }
                variants.add(new VoiceOutfitCard.Variant(
                        variant.id(),
                        variant.sku(),
                        variant.colorName(),
                        variant.colorHex(),
                        variant.size(),
                        variant.price(),
                        variant.stock()
                ));
            }
            Long selectedVariantId = selectVariantId(variants, preferredSize);
            items.add(new VoiceOutfitCard.Item(
                    product.id(),
                    product.slug(),
                    product.name(),
                    product.basePrice(),
                    product.primaryImageUrl(),
                    selectedVariantId,
                    variants
            ));
        }
        String title = trimToNull(intent.title());
        if (title == null) {
            title = "Gợi ý phối đồ SNIDEL";
        }
        return new VoiceOutfitCard(title, trimToNull(intent.reason()), items);
    }

    private static Long selectVariantId(List<VoiceOutfitCard.Variant> variants, String preferredSize) {
        if (variants == null || variants.isEmpty()) {
            return null;
        }
        String wanted = normalize(preferredSize);
        if (wanted != null) {
            for (VoiceOutfitCard.Variant variant : variants) {
                if (wanted.equals(normalize(variant.size()))) {
                    return variant.variantId();
                }
            }
        }
        return variants.size() == 1 ? variants.get(0).variantId() : null;
    }

    private ProductVariantResponse resolveInStockVariant(
            GeminiLlmClient.VoiceActionIntent intent,
            List<ProductVariantResponse> variants
    ) {
        if (variants == null || variants.isEmpty()) {
            return null;
        }
        List<ProductVariantResponse> inStock = new ArrayList<>();
        for (ProductVariantResponse variant : variants) {
            if (variant != null && variant.status() == CatalogStatus.ACTIVE && variant.stock() > 0) {
                inStock.add(variant);
            }
        }
        if (inStock.isEmpty()) {
            return null;
        }
        if (intent.variantId() != null) {
            for (ProductVariantResponse variant : inStock) {
                if (intent.variantId().equals(variant.id())) {
                    return variant;
                }
            }
        }
        String color = normalize(intent.colorName());
        String size = normalize(intent.size());
        if (color != null && size != null) {
            for (ProductVariantResponse variant : inStock) {
                if (color.equals(normalize(variant.colorName())) && size.equals(normalize(variant.size()))) {
                    return variant;
                }
            }
            return null;
        }
        if (size != null) {
            List<ProductVariantResponse> matches = new ArrayList<>();
            for (ProductVariantResponse variant : inStock) {
                if (size.equals(normalize(variant.size()))) {
                    matches.add(variant);
                }
            }
            return matches.size() == 1 ? matches.get(0) : null;
        }
        if (color != null) {
            List<ProductVariantResponse> matches = new ArrayList<>();
            for (ProductVariantResponse variant : inStock) {
                if (color.equals(normalize(variant.colorName()))) {
                    matches.add(variant);
                }
            }
            return matches.size() == 1 ? matches.get(0) : null;
        }
        return inStock.size() == 1 ? inStock.get(0) : null;
    }

    private List<VoiceProductCard> ensureActionProductIncluded(
            List<VoiceProductCard> products,
            VoiceAction action,
            VoiceCatalogContextService.CatalogSnapshot snapshot
    ) {
        if (action == null || action.slug() == null || action.slug().isBlank()) {
            return products;
        }
        for (VoiceProductCard card : products) {
            if (action.slug().equals(card.slug())) {
                return products;
            }
        }
        Map<String, ProductSummaryResponse> productsBySlug = snapshot.productsBySlug();
        ProductSummaryResponse product = productsBySlug == null ? null : productsBySlug.get(action.slug());
        if (product == null || product.status() != CatalogStatus.ACTIVE) {
            return products;
        }
        List<VoiceProductCard> merged = new ArrayList<>();
        merged.add(VoiceProductCard.from(product));
        for (VoiceProductCard card : products) {
            if (merged.size() >= MAX_RECOMMENDED) {
                break;
            }
            merged.add(card);
        }
        return List.copyOf(merged);
    }

    private static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed.toLowerCase(Locale.ROOT);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public record VoiceTurnResult(
            String userText,
            String replyText,
            String sttProvider,
            StreamingResponseBody body,
            List<VoiceProductCard> products,
            VoiceAction action,
            VoiceOutfitCard outfit,
            VoiceComparisonCard comparison
    ) {
        public VoiceTurnResult {
            products = products == null ? List.of() : List.copyOf(products);
        }

        public VoiceTurnResult(String userText, String replyText, String sttProvider, StreamingResponseBody body) {
            this(userText, replyText, sttProvider, body, List.of(), null, null, null);
        }

        public VoiceTurnResult(
                String userText,
                String replyText,
                String sttProvider,
                StreamingResponseBody body,
                List<VoiceProductCard> products,
                VoiceAction action
        ) {
            this(userText, replyText, sttProvider, body, products, action, null, null);
        }

        public VoiceTurnResult(
                String userText,
                String replyText,
                String sttProvider,
                StreamingResponseBody body,
                List<VoiceProductCard> products,
                VoiceAction action,
                VoiceOutfitCard outfit
        ) {
            this(userText, replyText, sttProvider, body, products, action, outfit, null);
        }
    }
}
