package com.snidel.store.catalog.entity;

import com.snidel.store.catalog.domain.StockMovementReason;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "stock_movements")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StockMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "variant_id", nullable = false)
    private Long variantId;

    @Column(name = "delta", nullable = false)
    private int delta;

    @Column(name = "before_stock", nullable = false)
    private int beforeStock;

    @Column(name = "after_stock", nullable = false)
    private int afterStock;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason_type", nullable = false, length = 32)
    private StockMovementReason reasonType;

    @Column(name = "reference_code", length = 64)
    private String referenceCode;

    @Column(name = "actor_type", nullable = false, length = 20)
    private String actorType;

    @Column(name = "actor_user_id")
    private Long actorUserId;

    @Column(name = "note", length = 300)
    private String note;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Builder
    public StockMovement(
            Long variantId,
            int delta,
            int beforeStock,
            int afterStock,
            StockMovementReason reasonType,
            String referenceCode,
            String actorType,
            Long actorUserId,
            String note
    ) {
        this.variantId = variantId;
        this.delta = delta;
        this.beforeStock = beforeStock;
        this.afterStock = afterStock;
        this.reasonType = reasonType;
        this.referenceCode = referenceCode;
        this.actorType = actorType;
        this.actorUserId = actorUserId;
        this.note = note;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof StockMovement other)) return false;
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
