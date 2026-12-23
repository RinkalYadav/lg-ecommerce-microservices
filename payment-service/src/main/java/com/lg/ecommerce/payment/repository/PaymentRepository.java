package com.lg.ecommerce.payment.repository;
import com.lg.ecommerce.payment.entity.Payment;
import java.time.Instant;
import java.util.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;
public interface PaymentRepository extends JpaRepository<Payment,Long>,JpaSpecificationExecutor<Payment>{
 Optional<Payment> findByPaymentNumber(String number);
 Optional<Payment> findByPaymentNumberAndCustomerId(String number,Long customer);
 Optional<Payment> findByActiveOrderNumber(String number);
 Optional<Payment> findByProviderOrderId(String id);
 Optional<Payment> findByProviderPaymentId(String id);
 @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select p from Payment p where p.id=:id") Optional<Payment> lock(@Param("id")long id);
 @Query("select p.id from Payment p where p.nextAttemptAt is not null and p.nextAttemptAt<=:now and (p.leaseUntil is null or p.leaseUntil<=:now) order by p.nextAttemptAt,p.id") List<Long> due(@Param("now")Instant now,Pageable page);
 long countByNextAttemptAtIsNotNull();
}
