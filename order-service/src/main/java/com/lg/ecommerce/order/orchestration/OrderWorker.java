package com.lg.ecommerce.order.orchestration;
import com.lg.ecommerce.order.client.InventoryClient;
import com.lg.ecommerce.order.config.OrderSettings;
import com.lg.ecommerce.order.enums.*;
import com.lg.ecommerce.order.exception.OrderException;
import org.springframework.stereotype.Service;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Optional;
@Service
public class OrderWorker {
 private final OrderTransactions tx;private final InventoryClient inventory;private final OrderSettings settings;private final MeterRegistry meters;
 public OrderWorker(OrderTransactions tx,InventoryClient inventory,OrderSettings settings,MeterRegistry meters){this.tx=tx;this.inventory=inventory;this.settings=settings;this.meters=meters;}
 // Never transactional. Each tx method commits before any HTTP call. Claim is fenced by its token.
 public void drive(long id){
  Optional<String> claim=tx.claim(id);if(claim.isEmpty())return;String token=claim.get();
  try{
   for(int step=0;step<settings.maxSteps();step++){
    WorkSnapshot w=tx.next(id,token);
    if(w.action()==WorkAction.RESERVE){
     var row=w.lines().stream().filter(r->r.state()!=ReservationState.RESERVED).findFirst();
     if(row.isEmpty()){if(tx.finish(id,token))return;continue;}
     reserve(w,row.get());
    }else if(w.action()==WorkAction.CONFIRM){
     var row=w.lines().stream().filter(r->r.state()!=ReservationState.CONFIRMED).findFirst();
     if(row.isEmpty()){if(tx.finish(id,token))return;continue;}confirm(w,row.get());
    }else{
     var row=w.lines().stream().filter(r->!r.noHold()).findFirst();
     if(row.isEmpty()){if(tx.finish(id,token))return;continue;}release(w,row.get());
    }
   }
   tx.yield(id,token);
  }catch(LostClaimException e){meters.counter("order.concurrency.conflicts").increment();}
   catch(RuntimeException e){
    // Durable intent remains; a timeout, malformed response, failed DB flush, or unknown remote state is NOT a clean failure.
    org.slf4j.LoggerFactory.getLogger(OrderWorker.class).warn("Order processing requires recovery: {}",e.getClass().getSimpleName());
    try{tx.recover(id,token,"WORK_RETRY_REQUIRED");}catch(LostClaimException ignored){meters.counter("order.concurrency.conflicts").increment();}
    // If DB recovery write itself fails, lease expiry allows a subsequent worker to reclaim.
   }
 }
 private void reserve(WorkSnapshot w,WorkSnapshot.Line r){
  var i=r.intent(w.customerId());
  if(r.state()==ReservationState.INTENT){
   InventoryClient.Reservation found;
   try{found=inventory.reserve(i);}catch(OrderException ex){if(ex.status()==409){tx.reservationRejected(w.orderId(),w.token());return;}throw ex;}
   tx.discovered(w.orderId(),w.token(),r.localId(),found);return;
  }
  if(r.state()==ReservationState.DISCOVERED){tx.observe(w.orderId(),w.token(),r.localId(),inventory.read(i,r.externalId()));return;}
  tx.reservationRejected(w.orderId(),w.token());
 }
 private void release(WorkSnapshot w,WorkSnapshot.Line r){
  meters.counter("order.compensation.attempts","action",w.action().name()).increment();
  var i=r.intent(w.customerId());
  if(r.state()==ReservationState.INTENT){
   // Atomic abort shares the RESERVE operation key. A late reserve cannot escape cleanup.
   var a=inventory.abort(i);if(a.sealed())tx.sealed(w.orderId(),w.token(),r.localId());
   else tx.discovered(w.orderId(),w.token(),r.localId(),a.reservation());return;
  }
  var current=inventory.read(i,r.externalId());
  if("CONFIRMED".equals(current.status())){tx.observe(w.orderId(),w.token(),r.localId(),current);throw OrderException.conflict("Confirmed reservation requires manual recovery");}
  if("RESERVED".equals(current.status())){
   current=inventory.transition(i,r.externalId(),false);
   if(!java.util.Set.of("RELEASED","EXPIRED","CONFIRMED").contains(current.status()))throw OrderException.unavailable("Reservation release unresolved");
  }
  tx.observe(w.orderId(),w.token(),r.localId(),current);
  if("CONFIRMED".equals(current.status()))throw OrderException.conflict("Confirmed reservation requires manual recovery");
 }
 private void confirm(WorkSnapshot w,WorkSnapshot.Line r){
  if(r.reservationId()==null)throw OrderException.conflict("Reservation missing for confirmation");
  var i=r.intent(w.customerId());var current=inventory.read(i,r.externalId());
  if("RESERVED".equals(current.status()))current=inventory.transition(i,r.externalId(),true);
  tx.observe(w.orderId(),w.token(),r.localId(),current);
  if(!"CONFIRMED".equals(current.status()))throw OrderException.conflict("Payment confirmation requires recovery");
 }
}
