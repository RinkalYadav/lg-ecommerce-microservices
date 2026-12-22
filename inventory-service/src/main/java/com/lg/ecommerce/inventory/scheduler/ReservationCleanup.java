package com.lg.ecommerce.inventory.scheduler;

import com.lg.ecommerce.inventory.service.impl.InventoryTransactions;
import io.micrometer.core.instrument.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import org.slf4j.*;
@Component
@ConditionalOnProperty(name="inventory.reservation.cleanup-enabled",havingValue="true",matchIfMissing=true)
public class ReservationCleanup {
    private final InventoryTransactions tx;
    private final int batch;
    private final MeterRegistry meters;
    private static final Logger log=LoggerFactory.getLogger(ReservationCleanup.class);
    public ReservationCleanup(InventoryTransactions tx,@Value("${inventory.reservation.cleanup-batch-size:100}") int batch,MeterRegistry meters){
        if(batch<1||batch>1000)throw new IllegalArgumentException("Invalid cleanup batch");
        this.tx=tx;this.batch=batch;this.meters=meters;
    }
    @Scheduled(fixedDelayString="${inventory.reservation.cleanup-interval-ms:60000}")
    public void cleanup(){
        var sample=Timer.start(meters);
        try{for(var id:tx.expired(batch)){try{tx.expire(id);}catch(RuntimeException ex){log.warn("Reservation cleanup will retry: {}",ex.getClass().getSimpleName());}}}
        finally{sample.stop(meters.timer("inventory.reservation.cleanup.duration"));}
    }
}
