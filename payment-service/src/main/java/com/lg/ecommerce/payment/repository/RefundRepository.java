package com.lg.ecommerce.payment.repository;
import com.lg.ecommerce.payment.entity.Refund;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;
import java.time.Instant;
import java.util.*;
public interface RefundRepository extends JpaRepository<Refund,Long>{
 @EntityGraph(attributePaths="payment") List<Refund> findByPayment_IdOrderByIdAsc(long id);
 @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select r from Refund r where r.id=:id") Optional<Refund> lock(@Param("id")long id);
 @Query("select r.id from Refund r where r.nextAttemptAt is not null and r.nextAttemptAt<=:now and (r.leaseUntil is null or r.leaseUntil<=:now) order by r.nextAttemptAt,r.id") List<Long> due(@Param("now")Instant now,Pageable page);
 @Query("select r.payment.id from Refund r where r.id=:id") Optional<Long> paymentId(@Param("id")long id);
}
