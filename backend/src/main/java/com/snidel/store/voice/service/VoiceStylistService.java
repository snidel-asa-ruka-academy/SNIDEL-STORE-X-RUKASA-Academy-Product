package com.snidel.store.voice.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.dto.response.ProductVariantResponse;
import com.snidel.store.voice.client.ElevenLabsTtsClient;
import com.snidel.store.voice.client.GeminiLlmClient;
import com.snidel.store.voice.client.SttFallbackOrchestrator;
import com.snidel.store.voice.dto.VoiceAction;
import com.snidel.store.voice.dto.VoiceHistoryMessage;
import com.snidel.store.voice.dto.VoiceProductCard;
import com.snidel.store.voice.util.TtsTextSanitizer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class VoiceStylistService {

    private static final int MAX_RECOMMENDED = 3;

    private final SttFallbackOrchestrator sttOrchestrator;
    private final GeminiLlmClient llmClient;
    private final ElevenLabsTtsClient ttsClient;
    private final VoiceCatalogContextService catalogContextService;

    public VoiceTurnResult processAudio(byte[] audioBytes, String contentType,
                                        List<VoiceHistoryMessage> history, String editionCode) {
        SttFallbackOrchestrator.SttResult stt = sttOrchestrator.transcribe(audioBytes, contentType);
        return processTurn(stt.text(), history, editionCode, stt.provider());
    }

    public VoiceTurnResult processText(String userText, List<VoiceHistoryMessage> history, String editionCode) {
        return processTurn(userText, history, editionCode, null);
    }

    private VoiceTurnResult processTurn(
            String userText,
            List<VoiceHistoryMessage> history,
            String editionCode,
            String sttProvider
    ) {
        VoiceCatalogContextService.CatalogSnapshot snapshot = catalogContextService.buildCatalogSnapshot(editionCode);
        GeminiLlmClient.LlmVoiceResult llmResult = llmClient.chatStructured(
                userText, history, editionCode, snapshot.promptContext());
        String sanitizedReply = TtsTextSanitizer.sanitizeForTts(llmResult.reply());
        StreamingResponseBody body = ttsClient.synthesize(sanitizedReply);

        List<VoiceProductCard> products = resolveRecommendedProducts(llmResult, snapshot, sanitizedReply);
        VoiceAction action = resolveAction(llmResult.action(), snapshot);
        products = ensureActionProductIncluded(products, action, snapshot);
        return new VoiceTurnResult(userText, sanitizedReply, sttProvider, body, products, action);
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
        if (intent == null || intent.type() == null || intent.slug() == null || intent.slug().isBlank()) {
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
        String type = intent.type().trim().toUpperCase(Locale.ROOT);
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

    public record VoiceTurnResult(
            String userText,
            String replyText,
            String sttProvider,
            StreamingResponseBody body,
            List<VoiceProductCard> products,
            VoiceAction action
    ) {
        public VoiceTurnResult(String userText, String replyText, String sttProvider, StreamingResponseBody body) {
            this(userText, replyText, sttProvider, body, List.of(), null);
        }

        public VoiceTurnResult {
            products = products == null ? List.of() : List.copyOf(products);
        }
    }
}
