package com.snidel.store.order.repository;

import com.snidel.store.order.dto.response.TopSellingProductResponse;
import com.snidel.store.order.entity.OrderItem;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    List<OrderItem> findByOrderIdOrderByIdAsc(Long orderId);

    List<OrderItem> findByOrderIdIn(Collection<Long> orderIds);

    /**
     * Verified purchase items for a user/product pair: completed orders, confirmed+paid orders,
     * or any non-cancelled paid order. Ordered newest first.
     */
    @Query("""
            SELECT oi FROM OrderItem oi
            JOIN Order o ON o.id = oi.orderId
            WHERE o.userId = :userId
              AND oi.productId = :productId
              AND (
                  o.status = com.snidel.store.order.domain.OrderStatus.COMPLETED
                  OR (o.status = com.snidel.store.order.domain.OrderStatus.CONFIRMED
                      AND o.paymentStatus = com.snidel.store.payment.api.PaymentStatus.PAID)
                  OR (o.paymentStatus = com.snidel.store.payment.api.PaymentStatus.PAID
                      AND o.status NOT IN (
                          com.snidel.store.order.domain.OrderStatus.CANCELLED,
                          com.snidel.store.order.domain.OrderStatus.REJECTED,
                          com.snidel.store.order.domain.OrderStatus.DELIVERY_FAILED))
              )
            ORDER BY o.createdAt DESC, oi.id DESC
            """)
    List<OrderItem> findVerifiedPurchaseItems(
            @Param("userId") Long userId,
            @Param("productId") Long productId
    );

    @Query("""
            SELECT new com.snidel.store.order.dto.response.TopSellingProductResponse(
                oi.productId,
                MAX(oi.productNameSnapshot),
                CAST(SUM(oi.quantity) AS int),
                COALESCE(SUM(oi.lineTotal), 0)
            )
            FROM OrderItem oi
            JOIN Order o ON o.id = oi.orderId
            WHERE (o.status = com.snidel.store.order.domain.OrderStatus.COMPLETED
                   OR o.paymentStatus = com.snidel.store.payment.api.PaymentStatus.PAID)
              AND o.status NOT IN (
                  com.snidel.store.order.domain.OrderStatus.CANCELLED,
                  com.snidel.store.order.domain.OrderStatus.REJECTED,
                  com.snidel.store.order.domain.OrderStatus.DELIVERY_FAILED
              )
              AND (:from IS NULL OR o.createdAt >= :from)
              AND (:to IS NULL OR o.createdAt <= :to)
            GROUP BY oi.productId
            ORDER BY SUM(oi.quantity) DESC
            """)
    List<TopSellingProductResponse> findTopSellingProducts(
            @Param("from") Instant from,
            @Param("to") Instant to,
            Pageable pageable
    );
}
