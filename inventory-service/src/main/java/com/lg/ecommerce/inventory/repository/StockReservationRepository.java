package com.lg.ecommerce.inventory.repository;

import com.lg.ecommerce.inventory.entity.StockReservation;
import com.lg.ecommerce.inventory.enums.ReservationStatus;
import jakarta.persistence.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
public interface StockReservationRepository extends JpaRepository<StockReservation,Long> {
    @EntityGraph(attributePaths="inventory") Optional<StockReservation> findByReservationId(UUID id);
    @Query("select r.inventory.productId from StockReservation r where r.reservationId=:id")
    Optional<Long> findProductId(@Param("id") UUID id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name="jakarta.persistence.lock.timeout",value="5000"))
    @Query("select r from StockReservation r where r.reservationId=:id")
    Optional<StockReservation> lockReservation(@Param("id") UUID id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from StockReservation r where r.inventory.id=:inventoryId and r.requesterId=:requesterId and r.referenceId=:reference")
    Optional<StockReservation> lockReference(@Param("inventoryId") long inventoryId,@Param("requesterId") long requesterId,@Param("reference") String reference);
    @Query("select r.reservationId from StockReservation r where r.status=:status and r.expiresAt<=:now order by r.expiresAt,r.id")
    List<UUID> findExpired(@Param("status") ReservationStatus status,@Param("now") LocalDateTime now,Pageable page);
}
