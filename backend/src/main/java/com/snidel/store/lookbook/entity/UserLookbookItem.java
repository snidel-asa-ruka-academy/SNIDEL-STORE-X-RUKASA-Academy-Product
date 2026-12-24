package com.snidel.store.lookbook.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Objects;

@Entity
@Table(name = "user_lookbook_items")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserLookbookItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "lookbook_id", nullable = false)
    private Long lookbookId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(name = "note", length = 200)
    private String note;

    @Builder
    public UserLookbookItem(Long lookbookId, Long productId, int displayOrder, String note) {
        this.lookbookId = lookbookId;
        this.productId = productId;
        this.displayOrder = displayOrder;
        this.note = note;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof UserLookbookItem other)) return false;
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
