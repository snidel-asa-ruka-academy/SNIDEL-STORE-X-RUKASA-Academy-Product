package com.snidel.store.fitcheck.service;

import tools.jackson.databind.json.JsonMapper;
import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.entity.ProductImage;
import com.snidel.store.catalog.repository.ProductImageRepository;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.fitcheck.dto.request.CastFitCheckVoteRequest;
import com.snidel.store.fitcheck.dto.request.CreateFitCheckRoomRequest;
import com.snidel.store.fitcheck.dto.response.AdminFitCheckRoomResponse;
import com.snidel.store.fitcheck.dto.response.FitCheckRoomResponse;
import com.snidel.store.fitcheck.entity.FitCheckRoom;
import com.snidel.store.fitcheck.repository.FitCheckRoomRepository;
import com.snidel.store.fitcheck.repository.FitCheckVoteRepository;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FitCheckServiceTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private FitCheckRoomRepository roomRepository;
    @Mock
    private FitCheckVoteRepository voteRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductImageRepository productImageRepository;
    @Spy
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @InjectMocks
    private FitCheckService service;

    private static Product product(long id, String slug) {
        Product product = Product.builder()
                .categoryId(1L)
                .name("Product " + id)
                .slug(slug)
                .editionCode("1023")
                .basePrice(new BigDecimal("1000000"))
                .status(CatalogStatus.ACTIVE)
                .build();
        product.setId(id);
        return product;
    }

    private static FitCheckRoom room(String code, List<String> slugs) {
        FitCheckRoom room = FitCheckRoom.builder()
                .roomCode(code)
                .title("Chốt đồ cuối tuần")
                .creatorName("Nguyen An")
                .productSlugsJson(toJson(slugs))
                .build();
        room.setId(50L);
        room.setCreatedAt(CREATED_AT);
        return room;
    }

    private static String toJson(List<String> slugs) {
        try {
            return JsonMapper.builder().build().writeValueAsString(slugs);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Test
    void createRoom_persistsRoomWithReadableCodeAndReturnsProducts() {
        when(productRepository.findBySlugInAndStatusAndDeletedAtIsNull(
                List.of("ao-tweed", "quan-jean"), CatalogStatus.ACTIVE))
                .thenReturn(List.of(product(1L, "ao-tweed"), product(2L, "quan-jean")));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(any()))
                .thenReturn(List.of(
                        ProductImage.builder()
                                .productId(1L)
                                .imageUrl("/images/scraped/ao-tweed-01.jpg")
                                .isPrimary(true)
                                .displayOrder(1)
                                .build()
                ));
        when(roomRepository.existsByRoomCode(any())).thenReturn(false);
        when(roomRepository.save(any(FitCheckRoom.class))).thenAnswer(invocation -> {
            FitCheckRoom room = invocation.getArgument(0);
            room.setId(50L);
            room.setCreatedAt(CREATED_AT);
            return room;
        });

        FitCheckRoomResponse response = service.createRoom(
                new CreateFitCheckRoomRequest("Chốt đồ cuối tuần", "Nguyen An", List.of("ao-tweed", "quan-jean")));

        assertThat(response.roomCode()).startsWith("FC-").hasSize(9);
        assertThat(response.roomCode().substring(3)).matches("[A-Z2-9]{6}");
        assertThat(response.title()).isEqualTo("Chốt đồ cuối tuần");
        assertThat(response.creatorName()).isEqualTo("Nguyen An");
        assertThat(response.createdAt()).isEqualTo(CREATED_AT);
        assertThat(response.products()).hasSize(2);
        assertThat(response.products().get(0).slug()).isEqualTo("ao-tweed");
        assertThat(response.products().get(0).primaryImageUrl()).isEqualTo("/images/scraped/ao-tweed-01.jpg");
        assertThat(response.products().get(1).primaryImageUrl()).isNull();
        assertThat(response.products().get(0).voteCount()).isZero();

        ArgumentCaptor<FitCheckRoom> captor = ArgumentCaptor.forClass(FitCheckRoom.class);
        verify(roomRepository).save(captor.capture());
        assertThat(captor.getValue().getProductSlugsJson()).isEqualTo("[\"ao-tweed\",\"quan-jean\"]");
        verifyNoInteractions(voteRepository);
    }

    @Test
    void createRoom_duplicateSlugs_returns400() {
        List<String> slugs = List.of("ao-tweed", "ao-tweed");

        assertThatThrownBy(() -> service.createRoom(
                new CreateFitCheckRoomRequest("Chốt đồ", "Nguyen An", slugs)))
                .isInstanceOf(BadRequestException.class)
                .hasFieldOrPropertyWithValue("code", "FIT_CHECK_DUPLICATE_PRODUCT");

        verifyNoInteractions(productRepository, roomRepository);
    }

    @Test
    void createRoom_unknownOrInactiveProduct_returns404() {
        when(productRepository.findBySlugInAndStatusAndDeletedAtIsNull(
                List.of("ao-tweed", "missing"), CatalogStatus.ACTIVE))
                .thenReturn(List.of(product(1L, "ao-tweed")));

        assertThatThrownBy(() -> service.createRoom(
                new CreateFitCheckRoomRequest("Chốt đồ", "Nguyen An", List.of("ao-tweed", "missing"))))
                .isInstanceOf(NotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "PRODUCT_NOT_FOUND");

        verify(roomRepository, never()).save(any());
    }

    @Test
    void getRoom_returnsProductsWithVoteCountsAndLatestVotes() {
        FitCheckRoom room = room("FC-ABC234", List.of("ao-tweed", "quan-jean"));
        when(roomRepository.findByRoomCode("FC-ABC234")).thenReturn(Optional.of(room));
        when(productRepository.findBySlugInAndStatusAndDeletedAtIsNull(
                List.of("ao-tweed", "quan-jean"), CatalogStatus.ACTIVE))
                .thenReturn(List.of(product(1L, "ao-tweed"), product(2L, "quan-jean")));
        when(voteRepository.countGroupedByProductSlug(50L)).thenReturn(List.of());
        when(voteRepository.findByRoomIdOrderByCreatedAtDescIdDesc(any(Long.class), any(Pageable.class)))
                .thenReturn(List.of());

        FitCheckRoomResponse response = service.getRoom("FC-ABC234");

        assertThat(response.roomCode()).isEqualTo("FC-ABC234");
        assertThat(response.products()).hasSize(2);
        assertThat(response.votes()).isEmpty();
    }

    @Test
    void getRoom_missing_returns404() {
        when(roomRepository.findByRoomCode("FC-MISSING")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getRoom("FC-MISSING"))
                .isInstanceOf(NotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "FIT_CHECK_ROOM_NOT_FOUND");
    }

    @Test
    void castVote_savesVoteAndReturnsUpdatedRoom() {
        FitCheckRoom room = room("FC-ABC234", List.of("ao-tweed", "quan-jean"));
        room.setId(50L);
        when(roomRepository.findByRoomCode("FC-ABC234")).thenReturn(Optional.of(room));
        when(productRepository.findBySlugInAndStatusAndDeletedAtIsNull(
                List.of("ao-tweed", "quan-jean"), CatalogStatus.ACTIVE))
                .thenReturn(List.of(product(1L, "ao-tweed"), product(2L, "quan-jean")));
        when(voteRepository.countGroupedByProductSlug(50L)).thenReturn(List.<Object[]>of(new Object[]{"ao-tweed", 2L}));
        when(voteRepository.findByRoomIdOrderByCreatedAtDescIdDesc(any(Long.class), any(Pageable.class)))
                .thenReturn(List.of());

        FitCheckRoomResponse response = service.castVote("FC-ABC234",
                new CastFitCheckVoteRequest("ao-tweed", "Tran Binh", "BEST_PICK", "Đẹp quá"));

        assertThat(response.products().get(0).voteCount()).isEqualTo(2);
        assertThat(response.products().get(1).voteCount()).isZero();
    }

    @Test
    void castVote_productOutsideRoom_returns400() {
        FitCheckRoom room = room("FC-ABC234", List.of("ao-tweed", "quan-jean"));
        room.setId(50L);
        when(roomRepository.findByRoomCode("FC-ABC234")).thenReturn(Optional.of(room));

        assertThatThrownBy(() -> service.castVote("FC-ABC234",
                new CastFitCheckVoteRequest("vay-da-hoi", "Tran Binh", "LOVE", null)))
                .isInstanceOf(BadRequestException.class)
                .hasFieldOrPropertyWithValue("code", "INVALID_PRODUCT_FOR_ROOM");

        verify(voteRepository, never()).save(any());
    }

    @Test
    void castVote_unknownRoom_returns404() {
        when(roomRepository.findByRoomCode("FC-MISSING")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.castVote("FC-MISSING",
                new CastFitCheckVoteRequest("ao-tweed", "Tran Binh", "LOVE", null)))
                .isInstanceOf(NotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "FIT_CHECK_ROOM_NOT_FOUND");

        verifyNoInteractions(voteRepository, productRepository, productImageRepository);
    }

    @Test
    void listAdminRooms_usesGroupedVoteCountAndParsesItemCount() {
        FitCheckRoom first = room("FC-ABC234", List.of("ao-tweed", "quan-jean"));
        FitCheckRoom second = room("FC-DEF567", List.of("ao-tweed"));
        second.setId(51L);
        when(roomRepository.findTop100ByOrderByCreatedAtDescIdDesc()).thenReturn(List.of(first, second));
        when(voteRepository.countGroupedByRoomId(List.of(50L, 51L)))
                .thenReturn(List.<Object[]>of(new Object[]{50L, 3L}));

        List<AdminFitCheckRoomResponse> result = service.listAdminRooms();

        assertThat(result).hasSize(2);
        assertThat(result.get(0).roomCode()).isEqualTo("FC-ABC234");
        assertThat(result.get(0).title()).isEqualTo("Chốt đồ cuối tuần");
        assertThat(result.get(0).creatorName()).isEqualTo("Nguyen An");
        assertThat(result.get(0).itemCount()).isEqualTo(2);
        assertThat(result.get(0).voteCount()).isEqualTo(3L);
        assertThat(result.get(0).createdAt()).isEqualTo(CREATED_AT);
        assertThat(result.get(1).itemCount()).isEqualTo(1);
        assertThat(result.get(1).voteCount()).isZero();

        verify(voteRepository).countGroupedByRoomId(List.of(50L, 51L));
        verifyNoInteractions(productRepository, productImageRepository);
    }

    @Test
    void listAdminRooms_empty_returnsEmptyWithoutVoteLookup() {
        when(roomRepository.findTop100ByOrderByCreatedAtDescIdDesc()).thenReturn(List.of());

        List<AdminFitCheckRoomResponse> result = service.listAdminRooms();

        assertThat(result).isEmpty();
        verifyNoInteractions(voteRepository);
    }
}
