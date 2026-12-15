package com.printq.repository;

import com.printq.entity.OrderStatus;
import com.printq.entity.PrintOrder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PrintOrderRepository extends JpaRepository<PrintOrder, UUID> {

    @EntityGraph(attributePaths = "files")
    Optional<PrintOrder> findByGuestToken(String guestToken);

    @EntityGraph(attributePaths = "files")
    Optional<PrintOrder> findByShopIdAndIdempotencyKey(UUID shopId, String idempotencyKey);

    @EntityGraph(attributePaths = "files")
    Optional<PrintOrder> findByIdAndShopId(UUID id, UUID shopId);

    @EntityGraph(attributePaths = "files")
    Page<PrintOrder> findByShopIdAndStatusInOrderByCreatedAtDesc(
            UUID shopId, Collection<OrderStatus> statuses, Pageable pageable);

    @EntityGraph(attributePaths = "files")
    Page<PrintOrder> findByShopIdAndStatusOrderByCreatedAtDesc(
            UUID shopId, OrderStatus status, Pageable pageable);

    @Query("""
            SELECT o FROM PrintOrder o
            WHERE o.shopId = :shopId AND o.createdAt >= :since
            """)
    List<PrintOrder> findDailyOrders(UUID shopId, OffsetDateTime since);

    @Query("""
            SELECT o FROM PrintOrder o
            WHERE o.shopId = :shopId
              AND o.paidAt IS NOT NULL
              AND o.paidAt >= :start
              AND o.paidAt < :end
            """)
    List<PrintOrder> findPaidOrdersInRange(UUID shopId, OffsetDateTime start, OffsetDateTime end);

    @Query("""
            SELECT o FROM PrintOrder o
            WHERE o.shopId = :shopId
              AND o.refundedAt IS NOT NULL
              AND o.refundedPaise > 0
              AND o.refundedAt >= :start
              AND o.refundedAt < :end
            """)
    List<PrintOrder> findRefundedOrdersInRange(UUID shopId, OffsetDateTime start, OffsetDateTime end);

    @Query("""
            SELECT o FROM PrintOrder o
            WHERE o.shopId = :shopId
              AND (
                (o.paidAt IS NOT NULL AND o.paidAt >= :start AND o.paidAt < :end)
                OR (o.refundedAt IS NOT NULL AND o.refundedPaise > 0 AND o.refundedAt >= :start AND o.refundedAt < :end)
              )
            ORDER BY COALESCE(o.paidAt, o.refundedAt) DESC
            """)
    List<PrintOrder> findSalesOrdersInRange(UUID shopId, OffsetDateTime start, OffsetDateTime end);
}
