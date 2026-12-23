package com.lg.ecommerce.order.scheduler;
import com.lg.ecommerce.order.repository.OrderRepository;
import com.lg.ecommerce.order.orchestration.*;
import com.lg.ecommerce.order.config.OrderSettings;
import com.lg.ecommerce.order.enums.OrderStatus;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.data.domain.PageRequest;
import java.time.Clock;
@Component
public class OrderSchedulers {
 private final OrderRepository orders;private final OrderTransactions tx;private final OrderWorker worker;private final Clock clock;private final OrderSettings settings;private final boolean recovery,expiration;
 public OrderSchedulers(OrderRepository orders,OrderTransactions tx,OrderWorker worker,Clock clock,OrderSettings settings,
 @Value("${order.recovery.enabled:true}") boolean recovery,@Value("${order.expiration.enabled:true}")boolean expiration,MeterRegistry meters){
  this.orders=orders;this.tx=tx;this.worker=worker;this.clock=clock;this.settings=settings;this.recovery=recovery;this.expiration=expiration;
  meters.gauge("order.recovery.backlog",orders,repo->{try{return repo.countByStatus(OrderStatus.RECOVERY_REQUIRED);}catch(RuntimeException ex){return Double.NaN;}});
 }
 @Scheduled(fixedDelayString="${order.recovery.interval-ms:30000}") public void recover(){if(recovery)runRecovery();}
 public void runRecovery(){for(long id:orders.due(clock.instant(),PageRequest.of(0,settings.batchSize())))attempt(id,false);}
 @Scheduled(fixedDelayString="${order.expiration.interval-ms:60000}") public void expire(){if(expiration)runExpiry();}
 public void runExpiry(){for(long id:orders.expired(OrderStatus.PENDING_PAYMENT,clock.instant(),PageRequest.of(0,settings.batchSize())))attempt(id,true);}
 private void attempt(long id,boolean expiry){try{if(!expiry||tx.requestExpiry(id))worker.drive(id);}catch(RuntimeException e){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Order scheduler will retry: {}",e.getClass().getSimpleName());}}
}
