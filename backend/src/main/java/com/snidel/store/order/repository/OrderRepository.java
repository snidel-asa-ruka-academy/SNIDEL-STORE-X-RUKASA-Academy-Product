package com.snidel.store.order.repository;

import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.payment.api.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    Optional<Order> findByOrderCode(String orderCode);

    boolean existsByOrderCode(String orderCode);

    @Query(value = "SELECT * FROM orders WHERE order_code = :orderCode FOR UPDATE", nativeQuery = true)
    Optional<Order> findByOrderCodeForUpdate(@Param("orderCode") String orderCode);

    @Query(value = "SELECT * FROM orders WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<Order> findByIdForUpdate(@Param("id") Long id);

    Optional<Order> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

    Optional<Order> findByGuestEmailAndIdempotencyKey(String guestEmail, String idempotencyKey);

    Page<Order> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    boolean existsByUserIdAndStatusNotIn(Long userId, Collection<OrderStatus> statuses);

    boolean existsByGuestEmailAndStatusNotIn(String guestEmail, Collection<OrderStatus> statuses);

    Page<Order> findByUserIdAndStatusOrderByCreatedAtDesc(Long userId, OrderStatus status, Pageable pageable);

    List<Order> findByUserIdIn(Collection<Long> userIds);

    @Query("""
            SELECT o FROM Order o
            WHERE (:status IS NULL OR o.status = :status)
              AND (:paymentStatus IS NULL OR o.paymentStatus = :paymentStatus)
            ORDER BY o.createdAt DESC, o.id DESC
            """)
    List<Order> findOrdersForExport(
            @Param("status") OrderStatus status,
            @Param("paymentStatus") PaymentStatus paymentStatus
    );

    @Query("""
            SELECT o FROM Order o
            WHERE (:status IS NULL OR o.status = :status)
              AND (:paymentStatus IS NULL OR o.paymentStatus = :paymentStatus)
            ORDER BY o.createdAt DESC
            """)
    Page<Order> findAdminOrders(
            @Param("status") OrderStatus status,
            @Param("paymentStatus") PaymentStatus paymentStatus,
            Pageable pageable
    );

    @Query("""
            SELECT o.id FROM Order o
            WHERE o.status = com.snidel.store.order.domain.OrderStatus.PENDING
              AND o.paymentMethod = com.snidel.store.payment.api.PaymentMethod.SEPAY
              AND o.paymentStatus = com.snidel.store.payment.api.PaymentStatus.UNPAID
              AND o.paymentExpiresAt IS NOT NULL
              AND o.paymentExpiresAt < :now
            """)
    List<Long> findExpiredSePayOrderIds(@Param("now") Instant now);

    @Query("""
            SELECT o.id FROM Order o
            WHERE o.status = com.snidel.store.order.domain.OrderStatus.PENDING
              AND o.paymentMethod = com.snidel.store.payment.api.PaymentMethod.COD
              AND o.createdAt < :cutoff
            """)
    List<Long> findStaleCodOrderIds(@Param("cutoff") Instant cutoff);

    @Query("""
            SELECT COALESCE(SUM(o.totalAmount), 0)
            FROM Order o
            WHERE (o.status = com.snidel.store.order.domain.OrderStatus.COMPLETED
                   OR o.paymentStatus = com.snidel.store.payment.api.PaymentStatus.PAID)
              AND o.status NOT IN (
                  com.snidel.store.order.domain.OrderStatus.CANCELLED,
                  com.snidel.store.order.domain.OrderStatus.REJECTED,
                  com.snidel.store.order.domain.OrderStatus.DELIVERY_FAILED
              )
              AND (:from IS NULL OR o.createdAt >= :from)
              AND (:to IS NULL OR o.createdAt <= :to)
            """)
    BigDecimal sumCompletedRevenue(@Param("from") Instant from, @Param("to") Instant to);

    @Query("""
            SELECT COUNT(o)
            FROM Order o
            WHERE (:from IS NULL OR o.createdAt >= :from)
              AND (:to IS NULL OR o.createdAt <= :to)
            """)
    long countOrdersInRange(@Param("from") Instant from, @Param("to") Instant to);

    @Query("""
            SELECT COUNT(o)
            FROM Order o
            WHERE o.status = :status
              AND (:from IS NULL OR o.createdAt >= :from)
              AND (:to IS NULL OR o.createdAt <= :to)
            """)
    long countOrdersByStatusInRange(
            @Param("status") OrderStatus status,
            @Param("from") Instant from,
            @Param("to") Instant to
    );
}
