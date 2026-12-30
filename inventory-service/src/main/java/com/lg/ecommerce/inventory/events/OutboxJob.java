package com.lg.ecommerce.inventory.events;

import java.time.Clock;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OutboxJob {
    private final OutboxRepository rows; private final OutboxSender sender;
    private final Clock clock; private final boolean enabled; private final int batchSize;
    public OutboxJob(OutboxRepository rows,OutboxSender sender,Clock clock,MeterRegistry metrics,
                     @Value("${events.publisher.enabled:false}") boolean enabled,
                     @Value("${events.outbox.batch-size:20}") int batchSize) {
        if(batchSize<1 || batchSize>200) throw new IllegalArgumentException("Invalid outbox batch size");
        this.rows=rows; this.sender=sender; this.clock=clock; this.enabled=enabled; this.batchSize=batchSize;
        metrics.gauge("s9.outbox.pending",rows,r->r.countByStatus("PENDING"));
        metrics.gauge("s9.outbox.parked.rows",rows,r->r.countByStatus("PARKED"));
    }
    @Scheduled(fixedDelayString="${events.outbox.interval-ms:1000}", scheduler="eventOutboxScheduler")
    public void run(){
        if(!enabled) return;
        for(var id:rows.due(clock.instant(),PageRequest.of(0,batchSize))) {
            try { sender.publish(id); }
            catch(RuntimeException e){
                LoggerFactory.getLogger(OutboxJob.class).warn("Outbox transaction failed: {}",e.getClass().getSimpleName());
            }
        }
    }
}
