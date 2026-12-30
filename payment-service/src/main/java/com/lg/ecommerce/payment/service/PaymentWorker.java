package com.lg.ecommerce.payment.service;
import com.lg.ecommerce.payment.client.OrderClient;
import com.lg.ecommerce.payment.config.PaymentSettings;
import com.lg.ecommerce.payment.enums.*;
import com.lg.ecommerce.payment.exception.PaymentException;
import com.lg.ecommerce.payment.provider.PaymentGateway;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import java.util.*;
@Component
public class PaymentWorker{
 private final PaymentTx tx;private final PaymentGateway gateway;private final OrderClient order;private final PaymentSettings settings;private final MeterRegistry meters;
 public PaymentWorker(PaymentTx t,PaymentGateway g,OrderClient o,PaymentSettings s,MeterRegistry m){tx=t;gateway=g;order=o;settings=s;meters=m;}
 public void drive(long id){
  if(!gateway.enabled())return;
  var claim=tx.claim(id);if(claim.isEmpty())return;var p=claim.get();String token=p.claimToken();boolean failure=false;
  try{
   if(p.providerOrderId()==null){
    if(!p.started()){
     if(!p.reservationExpiresAt().isAfter(java.time.Instant.now())){tx.start(id,token);order.expire(p.orderNumber());return;}
     var context=order.context(p.orderNumber());
     if(context.customerId()!=p.customerId()||!context.activeHolds()||!"PENDING_PAYMENT".equals(context.status())||context.amount().compareTo(p.amount())!=0||!p.currency().equals(context.currency()))throw PaymentException.conflict("Order context changed");
     if(!tx.start(id,token))return;
     p=tx.attach(id,token,gateway.createOrder(p.amountMinor(),p.currency(),p.paymentNumber()),gateway.keyId());
    }else{
     var ref=gateway.findOrder(p.paymentNumber());if(ref.isEmpty())throw PaymentException.unavailable("Provider order outcome unresolved");p=tx.attach(id,token,ref.get(),gateway.keyId());
    }
   }
   if(p.capturedAt()==null){
    PaymentTx.match(p,gateway.fetchOrder(p.providerOrderId()));
    var candidates=gateway.payments(p.providerOrderId());var captured=candidates.stream().filter(r->r.captured()&&Set.of("captured","refunded").contains(r.status())).toList();
    if(captured.size()>1)throw PaymentException.conflict("Multiple provider captures require review");
    if(!captured.isEmpty())tx.observe(id,gateway.fetchPayment(captured.get(0).id()));
    else {for(var ref:candidates){if("authorized".equals(ref.status()))tx.observe(id,ref);else if("failed".equals(ref.status())){var verified=gateway.fetchPayment(ref.id());if(!ref.id().equals(verified.id()))throw PaymentException.conflict("Payment association mismatch");tx.observe(id,verified);}}}
    p=tx.read(id);
   }
   if(p.capturedAt()!=null){
    if(p.settlementStatus()==SettlementStatus.RECOVERY_REQUIRED)return;
    if(p.settlementStatus()!=SettlementStatus.COMPLETED&&p.settlementStatus()!=SettlementStatus.REFUND_COMPLETED&&p.settlementStatus()!=SettlementStatus.REFUND_REQUIRED)
     p=tx.settlement(id,token,order.capture(p.orderNumber(),p.paymentNumber(),p.customerId(),p.amount(),p.currency()));
    if(p.settlementStatus()==SettlementStatus.REFUND_REQUIRED){order.expire(p.orderNumber());tx.automaticRefund(id,token);}
   }else {tx.expired(id,token);if(tx.read(id).status()==PaymentStatus.EXPIRED)order.expire(p.orderNumber());}
  }catch(RuntimeException e){failure=true;meters.counter("payment.recovery.retry","type","payment").increment();}
  finally{try{tx.finish(id,token,failure);}catch(RuntimeException ignored){meters.counter("payment.recovery.lease_lost").increment();}}
 }
 public void refund(long id){
  if(!gateway.enabled())return;var claim=tx.claimRefund(id);if(claim.isEmpty())return;var r=claim.get();var p=r.payment();String token=r.claimToken();boolean failure=false;
  try{
   if(r.status()!=RefundStatus.PROCESSED&&r.status()!=RefundStatus.FAILED){
    var actual=gateway.fetchPayment(p.providerPaymentId());if(!actual.id().equals(p.providerPaymentId())||!actual.orderId().equals(p.providerOrderId())||actual.amount()!=p.amountMinor()||!actual.currency().equals(p.currency())||!actual.captured())throw PaymentException.conflict("Refund capture association mismatch");
    PaymentGateway.RefundRef ref;
    if(r.providerRefundId()!=null)ref=gateway.fetchRefund(p.providerPaymentId(),r.providerRefundId());
    else if(!r.started()){
     // Unknown external refunds cannot be silently included in local commitments.
     if(actual.refunded()>p.refundedMinor())throw PaymentException.conflict("External refund needs reconciliation");
     if(!tx.startRefund(id,token))return;
     ref=gateway.createRefund(p.providerPaymentId(),r.amountMinor(),r.refundNumber());
    } else ref=gateway.findRefund(p.providerPaymentId(),r.refundNumber()).orElseThrow(()->PaymentException.unavailable("Refund outcome unresolved"));
    // Always use authoritative fetch before changing totals.
    var verified=gateway.fetchRefund(p.providerPaymentId(),ref.id());if(!ref.id().equals(verified.id()))throw PaymentException.conflict("Provider refund ID mismatch");r=tx.observeRefund(id,token,verified);
   }
   if(r.status()==RefundStatus.PROCESSED&&!r.orderNotified()){
    var current=tx.read(p.id());String result=order.refund(p.orderNumber(),p.paymentNumber(),p.customerId(),PaymentRules.major(current.refundedMinor()),p.currency());
    if(!Set.of("RECORDED","NOT_ASSOCIATED").contains(result))throw PaymentException.unavailable("Refund notification unresolved");tx.notified(id,token);
   }
  }catch(RuntimeException e){failure=true;meters.counter("payment.recovery.retry","type","refund").increment();}
  finally{try{tx.finishRefund(id,token,failure);}catch(RuntimeException ignored){meters.counter("payment.recovery.lease_lost").increment();}}
 }
 public void event(long id){
  if(!gateway.enabled())return;var claim=tx.claimEvent(id);if(claim.isEmpty())return;var e=claim.get();EventStatus result=EventStatus.RETRY;
  try{
   if(!Set.of("payment.authorized","payment.captured","payment.failed","order.paid","refund.created","refund.processed","refund.failed","refund.speed_changed").contains(e.type())){result=EventStatus.IGNORED;return;}
   PaymentGateway.PaymentRef evidence=e.paymentId()==null?null:gateway.fetchPayment(e.paymentId());
   String providerOrder=evidence==null?e.orderId():evidence.orderId();
   var matching=tx.lookup(providerOrder,e.paymentId());if(matching.isEmpty())return;long pId=matching.get();
   var p=tx.read(pId);if(evidence!=null){PaymentTx.match(p,gateway.fetchOrder(evidence.orderId()));tx.observe(pId,evidence);}
   tx.wake(pId);drive(pId);
   if(e.type().startsWith("refund.")){var ids=tx.wakeRefunds(pId,e.refundId());for(var r:ids)refund(r);}
   result=EventStatus.PROCESSED;
  }catch(RuntimeException ex){meters.counter("payment.recovery.retry","type","webhook").increment();}
  finally{tx.finishEvent(id,e.token(),result);}
 }
 @Scheduled(fixedDelayString="${payment.recovery.interval-ms:30000}") public void recover(){if(!settings.recover()||!gateway.enabled())return;for(long id:tx.due())safe(()->drive(id));for(long id:tx.dueRefunds())safe(()->refund(id));for(long id:tx.dueEvents())safe(()->event(id));}
 private void safe(Runnable task){try{task.run();}catch(RuntimeException e){meters.counter("payment.recovery.error").increment();}}
}
