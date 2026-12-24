package com.snidel.store.catalog.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.VibeSearchResponse;
import com.snidel.store.catalog.entity.Category;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.repository.CategoryRepository;
import com.snidel.store.catalog.repository.ProductImageRepository;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.voice.config.VoiceProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(MockitoExtension.class)
class VibeSearchServiceTest {

    @Mock
    private ProductRepository productRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private ProductVariantRepository variantRepository;
    @Mock
    private ProductImageRepository imageRepository;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    private VibeSearchService serviceWithKey(String apiKey) {
        VoiceProperties properties = new VoiceProperties(
                true,
                new VoiceProperties.Stt("", "", "", ""),
                new VoiceProperties.Llm(apiKey, "gemini-3.5-flash-lite", "https://example.com/v1"),
                new VoiceProperties.Tts("")
        );
        return new VibeSearchService(
                productRepository, categoryRepository, variantRepository, imageRepository,
                properties, RestClient.builder(), jsonMapper);
    }

    private VibeSearchService serviceWithRestClient(String apiKey, RestClient restClient) {
        VoiceProperties properties = new VoiceProperties(
                true,
                new VoiceProperties.Stt("", "", "", ""),
                new VoiceProperties.Llm(apiKey, "gemini-3.5-flash-lite", "https://example.com/v1"),
                new VoiceProperties.Tts("")
        );
        return new VibeSearchService(
                productRepository, categoryRepository, variantRepository, imageRepository,
                properties, restClient, jsonMapper);
    }

    private static Product product(
            long id,
            String name,
            String slug,
            String editionCode,
            long categoryId,
            String description,
            String stylingNote
    ) {
        Product product = Product.builder()
                .categoryId(categoryId)
                .name(name)
                .slug(slug)
                .editionCode(editionCode)
                .description(description)
                .stylingNote(stylingNote)
                .basePrice(BigDecimal.valueOf(2490000))
                .status(CatalogStatus.ACTIVE)
                .build();
        product.setId(id);
        return product;
    }

    private static Category category(long id, String name, String slug) {
        Category category = Category.builder()
                .name(name)
                .slug(slug)
                .status(CatalogStatus.ACTIVE)
                .build();
        category.setId(id);
        return category;
    }

    private void stubCatalog(List<Product> products, List<Category> categories, List<Object[]> stockRows) {
        when(productRepository.findByStatusAndDeletedAtIsNullOrderByIdAsc(CatalogStatus.ACTIVE))
                .thenReturn(products);
        when(categoryRepository.findByStatusOrderByDisplayOrderAscIdAsc(CatalogStatus.ACTIVE))
                .thenReturn(categories);
        List<Long> ids = products.stream().map(Product::getId).toList();
        when(imageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(ids))
                .thenReturn(List.of());
        when(variantRepository.sumStockByProductIds(ids, CatalogStatus.ACTIVE))
                .thenReturn(stockRows);
    }

    private List<Product> sampleProducts() {
        return List.of(
                product(1L, "Cardigan len dạ", "cardigan-len", "1023", 1L,
                        "Áo cardigan len ấm cho mùa đông", "Hợp cho chuyến đi Đà Lạt trời lạnh"),
                product(2L, "Váy ren dạ hội", "vay-ren", "1201", 2L,
                        "Váy ren sang trọng cho tiệc tối", "Phối pumps"),
                product(3L, "Túi xách da", "tui-xach", "1023", 3L,
                        "Túi đi làm thanh lịch", "Thanh lịch công sở")
        );
    }

    private List<Category> sampleCategories() {
        return List.of(
                category(1L, "Áo khoác", "ao-khoac"),
                category(2L, "Váy", "vay"),
                category(3L, "Phụ kiện", "phu-kien")
        );
    }

    @Test
    void search_blankQuery_throwsBadRequest() {
        VibeSearchService service = serviceWithKey("");

        assertThatThrownBy(() -> service.search("   ", 6))
                .isInstanceOf(BadRequestException.class)
                .extracting(ex -> ((BadRequestException) ex).getCode())
                .isEqualTo("VIBE_QUERY_REQUIRED");
        verifyNoInteractions(productRepository, categoryRepository, variantRepository, imageRepository);
    }

    @Test
    void search_daLatCold_returnsOuterwearFirst() {
        stubCatalog(sampleProducts(), sampleCategories(),
                List.<Object[]>of(new Object[]{1L, 8L}, new Object[]{2L, 4L}));
        VibeSearchService service = serviceWithKey("");

        VibeSearchResponse result = service.search("Đà Lạt trời lạnh", 6);

        assertThat(result.query()).isEqualTo("Đà Lạt trời lạnh");
        assertThat(result.mode()).isEqualTo(VibeSearchService.MODE_KEYWORD_FALLBACK);
        assertThat(result.summary()).isNotBlank();
        assertThat(result.items()).isNotEmpty();
        VibeSearchResponse.Item first = result.items().get(0);
        assertThat(first.product().slug()).isEqualTo("cardigan-len");
        assertThat(first.product().inStock()).isTrue();
        assertThat(first.matchScore()).isBetween(1, 100);
        assertThat(first.matchReason()).isNotBlank();
        assertThat(first.vibeTags()).contains("Giữ ấm nhẹ");
    }

    @Test
    void search_partyEvening_returnsDressFirst() {
        stubCatalog(sampleProducts(), sampleCategories(), List.<Object[]>of(new Object[]{2L, 3L}));
        VibeSearchService service = serviceWithKey("");

        VibeSearchResponse result = service.search("tiệc tối sang trọng", 6);

        assertThat(result.mode()).isEqualTo(VibeSearchService.MODE_KEYWORD_FALLBACK);
        assertThat(result.items()).isNotEmpty();
        VibeSearchResponse.Item first = result.items().get(0);
        assertThat(first.product().slug()).isEqualTo("vay-ren");
        assertThat(first.product().inStock()).isTrue();
        assertThat(first.vibeTags()).contains("Sang trọng");
        assertThat(first.matchScore()).isBetween(1, 100);
    }

    @Test
    void search_limitIsClampedBetweenOneAndTwelve() {
        List<Product> products = new ArrayList<>();
        for (int i = 1; i <= 15; i++) {
            products.add(product(i, "Cardigan len " + i, "cardigan-len-" + i, "1023", 1L,
                    "Áo cardigan len cho mùa đông lạnh", "Giữ ấm nhẹ"));
        }
        stubCatalog(products, List.of(category(1L, "Áo khoác", "ao-khoac")), List.of());
        VibeSearchService service = serviceWithKey("");

        assertThat(service.search("mùa đông lạnh", 0).items()).hasSize(1);
        assertThat(service.search("mùa đông lạnh", 99).items()).hasSize(12);
        assertThat(service.search("mùa đông lạnh", null).items()).hasSize(6);
        assertThat(service.search("mùa đông lạnh", 3).items()).hasSize(3);
    }

    @Test
    void search_whenGeminiKeyAbsent_usesKeywordFallback() {
        stubCatalog(sampleProducts(), sampleCategories(), List.of());
        VibeSearchService service = serviceWithKey("");

        VibeSearchResponse result = service.search("thanh lịch công sở", 6);

        assertThat(result.mode()).isEqualTo(VibeSearchService.MODE_KEYWORD_FALLBACK);
        assertThat(result.items()).extracting(item -> item.product().slug())
                .contains("tui-xach");
    }

    @Test
    void search_geminiConfigured_returnsAiVibeRanking() {
        stubCatalog(sampleProducts(), sampleCategories(), List.<Object[]>of(new Object[]{1L, 8L}));
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        VibeSearchService service = serviceWithRestClient("test-key", builder.build());

        String llmJson = "{\"summary\":\"Gợi ý trang phục thanh lịch, giữ ấm nhẹ cho buổi tối Đà Lạt.\","
                + "\"items\":["
                + "{\"slug\":\"cardigan-len\",\"matchScore\":92,"
                + "\"matchReason\":\"Cardigan len giữ ấm nhẹ, dễ phối.\","
                + "\"vibeTags\":[\"Thanh lịch\",\"Giữ ấm nhẹ\"]},"
                + "{\"slug\":\"slug-bia-999\",\"matchScore\":99,"
                + "\"matchReason\":\"Bịa\",\"vibeTags\":[\"Bịa\"]}]}";
        String envelope = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":"
                + jsonMapper.writeValueAsString(llmJson) + "}]}}]}";

        server.expect(requestTo("https://example.com/v1/models/gemini-3.5-flash-lite:generateContent"))
                .andExpect(header("x-goog-api-key", "test-key"))
                .andRespond(withSuccess(envelope, MediaType.APPLICATION_JSON));

        VibeSearchResponse result = service.search("Đà Lạt trời lạnh", 6);

        server.verify();
        assertThat(result.mode()).isEqualTo(VibeSearchService.MODE_AI_VIBE);
        assertThat(result.summary()).contains("Đà Lạt");
        assertThat(result.items()).hasSize(1);
        VibeSearchResponse.Item first = result.items().get(0);
        assertThat(first.product().slug()).isEqualTo("cardigan-len");
        assertThat(first.matchScore()).isEqualTo(92);
        assertThat(first.matchReason()).isEqualTo("Cardigan len giữ ấm nhẹ, dễ phối.");
        assertThat(first.vibeTags()).containsExactly("Thanh lịch", "Giữ ấm nhẹ");
    }

    @Test
    void search_geminiError_fallsBackToKeywordScorer() {
        stubCatalog(sampleProducts(), sampleCategories(), List.of());
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        VibeSearchService service = serviceWithRestClient("test-key", builder.build());

        server.expect(requestTo("https://example.com/v1/models/gemini-3.5-flash-lite:generateContent"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        VibeSearchResponse result = service.search("Đà Lạt trời lạnh", 6);

        server.verify();
        assertThat(result.mode()).isEqualTo(VibeSearchService.MODE_KEYWORD_FALLBACK);
        assertThat(result.items()).extracting(item -> item.product().slug())
                .contains("cardigan-len");
    }
}
