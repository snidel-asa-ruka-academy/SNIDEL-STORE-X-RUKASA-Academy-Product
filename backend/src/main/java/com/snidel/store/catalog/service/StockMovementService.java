package com.snidel.store.catalog.service;

import com.snidel.store.catalog.domain.StockMovementReason;
import com.snidel.store.catalog.dto.response.StockMovementResponse;
import com.snidel.store.catalog.entity.StockMovement;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.catalog.repository.StockMovementRepository;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class StockMovementService {

    private static final String ADMIN_ACTOR_TYPE = "ADMIN";

    private final StockMovementRepository stockMovementRepository;
    private final ProductVariantRepository variantRepository;

    @Transactional
    public StockMovement recordAdminAdjustment(Long variantId, int beforeStock, int afterStock) {
        StockMovement movement = StockMovement.builder()
                .variantId(variantId)
                .delta(afterStock - beforeStock)
                .beforeStock(beforeStock)
                .afterStock(afterStock)
                .reasonType(StockMovementReason.ADMIN_ADJUSTMENT)
                .actorType(ADMIN_ACTOR_TYPE)
                .build();
        return stockMovementRepository.save(movement);
    }

    @Transactional
    public StockMovement recordMovement(
            Long variantId,
            int beforeStock,
            int afterStock,
            StockMovementReason reasonType,
            String referenceCode,
            String actorType,
            Long actorUserId,
            String note
    ) {
        StockMovement movement = StockMovement.builder()
                .variantId(variantId)
                .delta(afterStock - beforeStock)
                .beforeStock(beforeStock)
                .afterStock(afterStock)
                .reasonType(reasonType)
                .referenceCode(referenceCode)
                .actorType(actorType)
                .actorUserId(actorUserId)
                .note(note)
                .build();
        return stockMovementRepository.save(movement);
    }

    @Transactional(readOnly = true)
    public List<StockMovementResponse> listRecentByVariant(Long variantId) {
        if (!variantRepository.existsById(variantId)) {
            throw new NotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy biến thể sản phẩm.");
        }
        return stockMovementRepository.findTop50ByVariantIdOrderByCreatedAtDescIdDesc(variantId)
                .stream()
                .map(StockMovementResponse::from)
                .toList();
    }
}
