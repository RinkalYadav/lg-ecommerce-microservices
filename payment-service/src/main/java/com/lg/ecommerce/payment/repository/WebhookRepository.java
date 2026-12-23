package com.lg.ecommerce.payment.repository;
import com.lg.ecommerce.payment.entity.WebhookEvent;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;
import java.time.Instant;
import java.util.*;
public interface WebhookRepository extends JpaRepository<WebhookEvent,Long>{
 Optional<WebhookEvent> findByProviderEventId(String id);
 @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select e from WebhookEvent e where e.id=:id") Optional<WebhookEvent> lock(@Param("id")long id);
 @Query("select e.id from WebhookEvent e where e.nextRetryAt is not null and e.nextRetryAt<=:now and (e.leaseUntil is null or e.leaseUntil<=:now) order by e.nextRetryAt,e.id")List<Long> due(@Param("now")Instant now,Pageable page);
}
