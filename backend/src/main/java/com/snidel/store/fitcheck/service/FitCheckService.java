package com.snidel.store.fitcheck.service;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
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
import com.snidel.store.fitcheck.dto.response.FitCheckRoomResponse.FitCheckProductResponse;
import com.snidel.store.fitcheck.dto.response.FitCheckRoomResponse.FitCheckVoteResponse;
import com.snidel.store.fitcheck.entity.FitCheckRoom;
import com.snidel.store.fitcheck.entity.FitCheckVote;
import com.snidel.store.fitcheck.repository.FitCheckRoomRepository;
import com.snidel.store.fitcheck.repository.FitCheckVoteRepository;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class FitCheckService {

    private static final String ROOM_CODE_PREFIX = "FC-";
    private static final String ROOM_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int ROOM_CODE_RANDOM_LENGTH = 6;
    private static final int MAX_VOTES_RETURNED = 30;
    private static final Pageable LATEST_VOTES = PageRequest.of(0, MAX_VOTES_RETURNED);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final FitCheckRoomRepository roomRepository;
    private final FitCheckVoteRepository voteRepository;
    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final JsonMapper jsonMapper;

    @Transactional
    public FitCheckRoomResponse createRoom(CreateFitCheckRoomRequest request) {
        List<String> slugs = validateSlugs(request.productSlugs());
        Map<String, Product> productsBySlug = loadActiveProducts(slugs);

        FitCheckRoom room = FitCheckRoom.builder()
                .roomCode(generateUniqueRoomCode())
                .title(request.title().trim())
                .creatorName(request.creatorName().trim())
                .productSlugsJson(toJson(slugs))
                .build();
        FitCheckRoom saved = roomRepository.save(room);

        return toResponse(saved, productsBySlug, loadPrimaryImages(productsBySlug), new HashMap<>(), List.of());
    }

    @Transactional(readOnly = true)
    public FitCheckRoomResponse getRoom(String roomCode) {
        FitCheckRoom room = requireRoom(roomCode);
        return buildRoomResponse(room);
    }

    @Transactional
    public FitCheckRoomResponse castVote(String roomCode, CastFitCheckVoteRequest request) {
        FitCheckRoom room = requireRoom(roomCode);
        List<String> roomSlugs = fromJson(room.getProductSlugsJson());
        String productSlug = request.productSlug().trim();
        if (!roomSlugs.contains(productSlug)) {
            throw new BadRequestException(
                    "INVALID_PRODUCT_FOR_ROOM",
                    "Sản phẩm không thuộc phòng fit-check này.",
                    "productSlug"
            );
        }

        voteRepository.save(FitCheckVote.builder()
                .roomId(room.getId())
                .productSlug(productSlug)
                .voterName(request.voterName().trim())
                .reaction(request.reaction())
                .comment(blankToNull(request.comment()))
                .build());

        return buildRoomResponse(room);
    }

    @Transactional(readOnly = true)
    public List<AdminFitCheckRoomResponse> listAdminRooms() {
        List<FitCheckRoom> rooms = roomRepository.findTop100ByOrderByCreatedAtDescIdDesc();
        if (rooms.isEmpty()) {
            return List.of();
        }
        List<Long> roomIds = rooms.stream()
                .map(FitCheckRoom::getId)
                .filter(Objects::nonNull)
                .toList();
        Map<Long, Long> voteCountsByRoomId = new HashMap<>();
        if (!roomIds.isEmpty()) {
            for (Object[] row : voteRepository.countGroupedByRoomId(roomIds)) {
                voteCountsByRoomId.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
            }
        }
        return rooms.stream()
                .map(room -> new AdminFitCheckRoomResponse(
                        room.getRoomCode(),
                        room.getTitle(),
                        room.getCreatorName(),
                        fromJson(room.getProductSlugsJson()).size(),
                        voteCountsByRoomId.getOrDefault(room.getId(), 0L),
                        room.getCreatedAt()
                ))
                .toList();
    }

    private FitCheckRoomResponse buildRoomResponse(FitCheckRoom room) {
        List<String> slugs = fromJson(room.getProductSlugsJson());
        Map<String, Product> productsBySlug = productRepository
                .findBySlugInAndStatusAndDeletedAtIsNull(slugs, CatalogStatus.ACTIVE).stream()
                .collect(Collectors.toMap(Product::getSlug, Function.identity(), (a, b) -> a));
        Map<String, String> primaryImages = loadPrimaryImages(productsBySlug);
        Map<String, Long> voteCounts = new HashMap<>();
        for (Object[] row : voteRepository.countGroupedByProductSlug(room.getId())) {
            voteCounts.put((String) row[0], ((Number) row[1]).longValue());
        }
        List<FitCheckVote> votes = voteRepository.findByRoomIdOrderByCreatedAtDescIdDesc(room.getId(), LATEST_VOTES);

        return toResponse(room, productsBySlug, primaryImages, voteCounts, votes);
    }

    private FitCheckRoomResponse toResponse(
            FitCheckRoom room,
            Map<String, Product> productsBySlug,
            List<FitCheckVote> votes
    ) {
        return toResponse(room, productsBySlug, Map.of(), new HashMap<>(), votes);
    }

    private FitCheckRoomResponse toResponse(
            FitCheckRoom room,
            Map<String, Product> productsBySlug,
            Map<String, String> primaryImages,
            Map<String, Long> voteCounts,
            List<FitCheckVote> votes
    ) {
        List<String> slugs = fromJson(room.getProductSlugsJson());
        List<FitCheckProductResponse> products = slugs.stream()
                .map(slug -> {
                    Product product = productsBySlug.get(slug);
                    if (product == null) {
                        return null;
                    }
                    return new FitCheckProductResponse(
                            product.getSlug(),
                            product.getName(),
                            product.getBasePrice(),
                            primaryImages.get(slug),
                            product.getEditionCode(),
                            voteCounts.getOrDefault(slug, 0L)
                    );
                })
                .toList();
        List<FitCheckVoteResponse> voteResponses = votes.stream()
                .map(vote -> new FitCheckVoteResponse(
                        vote.getProductSlug(),
                        vote.getVoterName(),
                        vote.getReaction(),
                        vote.getComment(),
                        vote.getCreatedAt()
                ))
                .toList();
        return new FitCheckRoomResponse(
                room.getRoomCode(),
                room.getTitle(),
                room.getCreatorName(),
                products,
                voteResponses,
                room.getCreatedAt()
        );
    }

    private FitCheckRoom requireRoom(String roomCode) {
        return roomRepository.findByRoomCode(roomCode)
                .orElseThrow(() -> new NotFoundException(
                        "FIT_CHECK_ROOM_NOT_FOUND", "Không tìm thấy phòng fit-check."));
    }

    private static List<String> validateSlugs(List<String> productSlugs) {
        List<String> slugs = productSlugs.stream()
                .map(slug -> slug == null ? "" : slug.trim())
                .toList();
        if (slugs.stream().anyMatch(String::isBlank)) {
            throw new BadRequestException("FIT_CHECK_INVALID_PRODUCT", "Sản phẩm không hợp lệ.", "productSlugs");
        }
        Set<String> distinct = new LinkedHashSet<>(slugs);
        if (distinct.size() != slugs.size()) {
            throw new BadRequestException(
                    "FIT_CHECK_DUPLICATE_PRODUCT",
                    "Sản phẩm trong phòng fit-check không được trùng nhau.",
                    "productSlugs"
            );
        }
        return List.copyOf(distinct);
    }

    private Map<String, Product> loadActiveProducts(List<String> slugs) {
        Map<String, Product> productsBySlug = productRepository
                .findBySlugInAndStatusAndDeletedAtIsNull(slugs, CatalogStatus.ACTIVE).stream()
                .collect(Collectors.toMap(Product::getSlug, Function.identity(), (a, b) -> a));
        if (productsBySlug.size() != slugs.size()) {
            throw new NotFoundException(
                    "PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm hợp lệ trong phòng fit-check.");
        }
        return productsBySlug;
    }

    private Map<String, String> loadPrimaryImages(Map<String, Product> productsBySlug) {
        if (productsBySlug.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> slugsById = new HashMap<>();
        for (Product product : productsBySlug.values()) {
            slugsById.put(product.getId(), product.getSlug());
        }
        Map<String, String> primaryImages = new LinkedHashMap<>();
        for (ProductImage image : productImageRepository
                .findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(slugsById.keySet())) {
            primaryImages.putIfAbsent(slugsById.get(image.getProductId()), image.getImageUrl());
        }
        return primaryImages;
    }

    private String generateUniqueRoomCode() {
        for (int attempt = 0; attempt < 5; attempt++) {
            String candidate = ROOM_CODE_PREFIX + randomCode();
            if (!roomRepository.existsByRoomCode(candidate)) {
                return candidate;
            }
        }
        throw new ConflictException(
                "FIT_CHECK_ROOM_CODE_COLLISION", "Không thể tạo mã phòng, vui lòng thử lại.");
    }

    private static String randomCode() {
        StringBuilder sb = new StringBuilder(ROOM_CODE_RANDOM_LENGTH);
        for (int i = 0; i < ROOM_CODE_RANDOM_LENGTH; i++) {
            sb.append(ROOM_CODE_ALPHABET.charAt(RANDOM.nextInt(ROOM_CODE_ALPHABET.length())));
        }
        return sb.toString();
    }

    private String toJson(List<String> slugs) {
        try {
            return jsonMapper.writeValueAsString(slugs);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Không thể mã hoá danh sách sản phẩm.", ex);
        }
    }

    private List<String> fromJson(String json) {
        try {
            return jsonMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (JacksonException ex) {
            throw new IllegalStateException("Không thể đọc danh sách sản phẩm của phòng.", ex);
        }
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
