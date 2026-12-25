package com.snidel.store.catalog.service;

import com.snidel.store.catalog.domain.StockMovementReason;
import com.snidel.store.catalog.entity.StockMovement;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.catalog.repository.StockMovementRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StockMovementServiceTest {

    @Mock
    private StockMovementRepository stockMovementRepository;
    @Mock
    private ProductVariantRepository variantRepository;

    @InjectMocks
    private StockMovementService stockMovementService;

    @Test
    void recordMovement_persistsFullLedgerEntry() {
        when(stockMovementRepository.save(any(StockMovement.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        StockMovement movement = stockMovementService.recordMovement(
                10L, 15, 12, StockMovementReason.ORDER_PLACED,
                "SO-2026-ABCD1234", "CUSTOMER", 1L, "Đơn hàng mới");

        assertThat(movement.getVariantId()).isEqualTo(10L);
        assertThat(movement.getBeforeStock()).isEqualTo(15);
        assertThat(movement.getAfterStock()).isEqualTo(12);
        assertThat(movement.getDelta()).isEqualTo(-3);
        assertThat(movement.getReasonType()).isEqualTo(StockMovementReason.ORDER_PLACED);
        assertThat(movement.getReferenceCode()).isEqualTo("SO-2026-ABCD1234");
        assertThat(movement.getActorType()).isEqualTo("CUSTOMER");
        assertThat(movement.getActorUserId()).isEqualTo(1L);
        assertThat(movement.getNote()).isEqualTo("Đơn hàng mới");
    }

    @Test
    void recordMovement_restockHasPositiveDelta() {
        when(stockMovementRepository.save(any(StockMovement.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        StockMovement movement = stockMovementService.recordMovement(
                7L, 0, 2, StockMovementReason.ORDER_CANCELLED,
                "SO-2026-XYZ98765", "SYSTEM", null, null);

        assertThat(movement.getDelta()).isEqualTo(2);
        assertThat(movement.getReasonType()).isEqualTo(StockMovementReason.ORDER_CANCELLED);
        assertThat(movement.getActorUserId()).isNull();

        ArgumentCaptor<StockMovement> captor = ArgumentCaptor.forClass(StockMovement.class);
        verify(stockMovementRepository).save(captor.capture());
        assertThat(captor.getValue().getAfterStock()).isEqualTo(2);
    }

    @Test
    void recordAdminAdjustment_keepsAdminActorAndReason() {
        when(stockMovementRepository.save(any(StockMovement.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        StockMovement movement = stockMovementService.recordAdminAdjustment(10L, 5, 8);

        assertThat(movement.getReasonType()).isEqualTo(StockMovementReason.ADMIN_ADJUSTMENT);
        assertThat(movement.getActorType()).isEqualTo("ADMIN");
        assertThat(movement.getDelta()).isEqualTo(3);
    }
}
