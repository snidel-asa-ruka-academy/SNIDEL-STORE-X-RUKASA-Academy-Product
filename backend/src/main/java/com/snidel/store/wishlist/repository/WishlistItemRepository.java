package com.snidel.store.wishlist.repository;

import com.snidel.store.wishlist.entity.WishlistItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface WishlistItemRepository extends JpaRepository<WishlistItem, Long> {

    List<WishlistItem> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    Optional<WishlistItem> findByUserIdAndProductId(Long userId, Long productId);

    long countByProductId(Long productId);

    @Query("""
            SELECT w.productId, COUNT(w)
            FROM WishlistItem w
            GROUP BY w.productId
            """)
    List<Object[]> countByProductId();
}
