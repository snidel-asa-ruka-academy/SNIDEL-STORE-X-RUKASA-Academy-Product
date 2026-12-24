package com.snidel.store.closet.repository;

import com.snidel.store.order.entity.OrderItem;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ClosetPurchaseRepository extends Repository<OrderItem, Long> {

    @Query("""
            SELECT new com.snidel.store.closet.repository.ClosetPurchaseRow(
                oi.productId,
                oi.productNameSnapshot,
                oi.colorSnapshot,
                oi.sizeSnapshot,
                oi.imageUrlSnapshot,
                o.orderCode,
                o.createdAt
            )
            FROM OrderItem oi
            JOIN Order o ON o.id = oi.orderId
            WHERE o.userId = :userId
              AND o.status = com.snidel.store.order.domain.OrderStatus.COMPLETED
            ORDER BY o.createdAt DESC, oi.id DESC
            """)
    List<ClosetPurchaseRow> findCompletedPurchaseRows(@Param("userId") Long userId);
}
