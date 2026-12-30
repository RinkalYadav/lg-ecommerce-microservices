package com.lg.ecommerce.inventory.events;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface OutboxRepository extends JpaRepository<OutboxEvent,Long> {
    boolean existsByEventId(String eventId);
    long countByStatus(String status);

    // A parked predecessor intentionally blocks later events in this stream.
    @Query("select o.id from OutboxEvent o where o.status='PENDING' and o.nextAttemptAt<=:now "
         + "and not exists (select p.id from OutboxEvent p where p.topic=o.topic and "
         + "p.aggregateId=o.aggregateId and p.id<o.id and p.status<>'PUBLISHED') order by o.id")
    List<Long> due(@Param("now") Instant now, Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OutboxEvent o where o.id=:id")
    Optional<OutboxEvent> lock(@Param("id") long id);

    @Query("select count(p) from OutboxEvent p where p.topic=:topic and p.aggregateId=:aggregate "
         + "and p.id<:id and p.status<>'PUBLISHED'")
    long predecessors(@Param("topic") String topic,@Param("aggregate") String aggregate,@Param("id") long id);
}
