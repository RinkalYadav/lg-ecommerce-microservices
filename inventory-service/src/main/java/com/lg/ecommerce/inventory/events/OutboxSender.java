package com.lg.ecommerce.inventory.events;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OutboxSender {
    private final OutboxRepository rows; private final KafkaTemplate<String,String> kafka;
    private final Clock clock; private final MeterRegistry metrics;
    private final int maxAttempts;
    public OutboxSender(OutboxRepository rows,KafkaTemplate<String,String> kafka,Clock clock,MeterRegistry metrics,
                        @Value("${events.outbox.max-attempts:12}") int maxAttempts) {
        if(maxAttempts<1 || maxAttempts>100) throw new IllegalArgumentException("Invalid outbox retry limit");
        this.rows=rows; this.kafka=kafka; this.clock=clock; this.metrics=metrics; this.maxAttempts=maxAttempts;
    }

    // Separate transaction and locked row: never hold a business entity lock while sending.
    @Transactional
    public void publish(long id) {
        var found=rows.lock(id); if(found.isEmpty()) return;
        var row=found.get(); var now=clock.instant();
        if(!"PENDING".equals(row.status) || row.nextAttemptAt.isAfter(now) ||
           rows.predecessors(row.topic,row.aggregateId,row.id)>0) return;
        try {
            var metadata=kafka.send(row.topic,row.messageKey,row.payload).get(25,TimeUnit.SECONDS).getRecordMetadata();
            if(metadata.offset()<0) throw new IllegalStateException("Broker acknowledgement required");
            row.status="PUBLISHED"; row.publishedAt=clock.instant();
        } catch(InterruptedException e) {
            Thread.currentThread().interrupt(); throw new IllegalStateException("Publisher interrupted");
        } catch(Exception e) {
            row.attempts++;
            row.status=row.attempts>=maxAttempts?"PARKED":"PENDING";
            row.nextAttemptAt=clock.instant().plusSeconds(Math.min(300L,1L<<Math.min(row.attempts,8)));
            metrics.counter("s9.outbox.failure").increment();
            if("PARKED".equals(row.status)) metrics.counter("s9.outbox.parked").increment();
            return;
        }
        // Count a publish only after the status transaction commits.
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
            new org.springframework.transaction.support.TransactionSynchronization(){
                @Override public void afterCommit(){
                    metrics.counter("s9.outbox.published").increment();
                    metrics.timer("s9.outbox.delay").record(Duration.between(row.createdAt,row.publishedAt).abs());
                }
            });
    }
}
