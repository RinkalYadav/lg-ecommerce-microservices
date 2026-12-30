package com.lg.ecommerce.payment.service;
import com.lg.ecommerce.payment.client.OrderClient;
import com.lg.ecommerce.payment.config.PaymentSettings;
import com.lg.ecommerce.payment.entity.*;
import com.lg.ecommerce.payment.enums.*;
import com.lg.ecommerce.payment.exception.PaymentException;
import com.lg.ecommerce.payment.provider.PaymentGateway.*;
import com.lg.ecommerce.payment.repository.*;
import java.time.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
public class PaymentTx{
 public record View(long id,String paymentNumber,String orderNumber,long customerId,BigDecimal amount,long amountMinor,String currency,String providerOrderId,String providerPaymentId,PaymentStatus status,SettlementStatus settlementStatus,Instant reservationExpiresAt,Instant createdAt,Instant updatedAt,Instant capturedAt,long refundedMinor,long committedMinor,boolean started,String claimToken){}
 public record RefundView(long id,String refundNumber,View payment,long amountMinor,String reasonCode,RefundStatus status,String providerRefundId,boolean started,boolean orderNotified,Instant createdAt,Instant completedAt,String claimToken){}
 public record Op(long paymentId,Long refundId){}
 public record Event(long id,String type,String orderId,String paymentId,String refundId,String token){}
 private final com.lg.ecommerce.payment.events.OutboxWriter eventOutbox;
 @org.springframework.beans.factory.annotation.Value("${events.topic.payments:lg.payments.v1}") private String paymentTopic;
 private final PaymentRepository payments;private final RefundRepository refunds;private final OperationRepository ops;private final HistoryRepository history;private final WebhookRepository events;private final PaymentSettings settings;private final Clock clock;private final io.micrometer.core.instrument.MeterRegistry meters;
 public PaymentTx(PaymentRepository p,RefundRepository r,OperationRepository o,HistoryRepository h,WebhookRepository e,PaymentSettings s,Clock c,io.micrometer.core.instrument.MeterRegistry m,com.lg.ecommerce.payment.events.OutboxWriter eventOutbox){this.eventOutbox=eventOutbox;payments=p;refunds=r;ops=o;history=h;events=e;settings=s;clock=c;meters=m; m.gauge("payment.recovery.backlog",payments,x->x.countByNextAttemptAtIsNotNull());}
 private Instant now(){return clock.instant();}
 private Instant retry(int n){return now().plusMillis(Math.min(300000L,settings.retryMs()*(1L<<Math.min(6,Math.max(0,n)))));}
 private Payment lock(long id){return payments.lock(id).orElseThrow(()->PaymentException.missing("Payment not found"));}
 private Payment byNumber(String n){return payments.findByPaymentNumber(n).orElseThrow(()->PaymentException.missing("Payment not found"));}
 private View view(Payment p){return new View(p.id,p.paymentNumber,p.orderNumber,p.customerId,p.amount,p.amountMinor,p.currency,p.providerOrderId,p.providerPaymentId,p.status,p.settlementStatus,p.reservationExpiresAt,p.createdAt,p.updatedAt,p.capturedAt,p.refundedMinor,p.refundCommittedMinor,p.providerCreationStarted,p.claimToken);}
 private RefundView view(Refund r,Payment p){return new RefundView(r.id,r.refundNumber,view(p),r.amountMinor,r.reasonCode,r.status,r.providerRefundId,r.providerCreationStarted,r.orderNotified,r.createdAt,r.completedAt,r.claimToken);}
 private void status(Payment p,PaymentStatus s,String reason){if(p.status!=s){history.save(new PaymentHistory(p.id,null,p.status.name(),s.name(),reason,"SYSTEM",now()));p.status=s;meters.counter("payment.state.transitions","status",s.name()).increment();}p.updatedAt=now();}
 private void refundStatus(Payment p,Refund r,RefundStatus s,String reason){if(r.status!=s){history.save(new PaymentHistory(p.id,r.id,r.status.name(),s.name(),reason,"SYSTEM",now()));r.status=s;meters.counter("payment.refund.transitions","status",s.name()).increment();}r.updatedAt=now();}
 private Optional<Op> op(String actor,String type,String key,String fp){return ops.findByActorAndOperationTypeAndKeyHash(actor,type,key).map(o->{if(!o.fingerprint.equals(fp))throw PaymentException.conflict("Idempotency key already used for different request");return new Op(o.paymentId,o.refundId);});}
 @Transactional(readOnly=true) public Optional<Op> existing(String actor,String type,String key,String fp){return op(actor,type,key,fp);}
 @Transactional public long initiate(long customer,String key,String fp,OrderClient.Context c){
  String actor="CUSTOMER:"+customer;var replay=op(actor,"INITIATE",key,fp);if(replay.isPresent())return replay.get().paymentId();
  if(payments.findByActiveOrderNumber(c.orderNumber()).isPresent())throw PaymentException.conflict("Payment attempt already exists for this order");
  if(c.customerId()!=customer)throw PaymentException.missing("Order not found");
  if(!"PENDING_PAYMENT".equals(c.status())||!c.activeHolds()||c.acceptedPaymentNumber()!=null||c.reservationExpiresAt()==null||!c.reservationExpiresAt().isAfter(now().plusSeconds(settings.minimumSeconds())))throw PaymentException.conflict("Order is not payable or reservation window is too short");
  long minor=PaymentRules.minor(c.amount(),c.currency());
  var p=payments.saveAndFlush(new Payment(PaymentRules.number("PAY"),c.orderNumber(),customer,PaymentRules.major(minor),minor,c.currency(),c.reservationExpiresAt(),now()));
  status(p,PaymentStatus.INITIATING,"PROVIDER_INTENT");ops.saveAndFlush(new PaymentOperation(actor,"INITIATE",key,fp,p.id,null,now()));return p.id;
 }
 @Transactional(readOnly=true) public View read(long id){return view(payments.findById(id).orElseThrow(()->PaymentException.missing("Payment not found")));}
 @Transactional(readOnly=true) public View owned(String n,long customer){return view(payments.findByPaymentNumberAndCustomerId(n,customer).orElseThrow(()->PaymentException.missing("Payment not found")));}
 @Transactional(readOnly=true) public Optional<Long> lookup(String orderId,String paymentId){if(orderId!=null){var p=payments.findByProviderOrderId(orderId);if(p.isPresent())return p.map(x->x.id);}return paymentId==null?Optional.empty():payments.findByProviderPaymentId(paymentId).map(x->x.id);}
 @Transactional(readOnly=true) public Page<View> list(long customer,PaymentStatus status,String order,Instant from,Instant to,Pageable page){
  Specification<Payment> spec=(r,q,b)->{var conditions=new ArrayList<jakarta.persistence.criteria.Predicate>();conditions.add(b.equal(r.get("customerId"),customer));if(status!=null)conditions.add(b.equal(r.get("status"),status));if(order!=null)conditions.add(b.equal(r.get("orderNumber"),order));if(from!=null)conditions.add(b.greaterThanOrEqualTo(r.<Instant>get("createdAt"),from));if(to!=null)conditions.add(b.lessThanOrEqualTo(r.<Instant>get("createdAt"),to));return b.and(conditions.toArray(jakarta.persistence.criteria.Predicate[]::new));};return payments.findAll(spec,page).map(this::view);
 }
 @Transactional public Optional<View> claim(long id){var p=lock(id);if(p.nextAttemptAt==null||p.nextAttemptAt.isAfter(now())||(p.leaseUntil!=null&&p.leaseUntil.isAfter(now())))return Optional.empty();p.claimToken=UUID.randomUUID().toString();p.leaseUntil=now().plusSeconds(settings.leaseSeconds());return Optional.of(view(p));}
 private Payment claimed(long id,String token){var p=lock(id);if(!Objects.equals(p.claimToken,token)||token==null)throw PaymentException.conflict("Payment work lease lost");return p;}
 @Transactional public boolean start(long id,String token){var p=claimed(id,token);if(p.providerCreationStarted)return false;if(!p.reservationExpiresAt.isAfter(now())){status(p,PaymentStatus.EXPIRED,"BEFORE_PROVIDER_CREATION");p.nextAttemptAt=null;return false;}p.providerCreationStarted=true;return true;}
 public static void match(View p,OrderRef r){if(!p.paymentNumber().equals(r.receipt())||p.amountMinor()!=r.amount()||!p.currency().equals(r.currency())||(p.providerOrderId()!=null&&!p.providerOrderId().equals(r.id())))throw PaymentException.conflict("Provider order mismatch");}
 @Transactional public View attach(long id,String token,OrderRef order,String keyId){var p=claimed(id,token);match(view(p),order);p.providerOrderId=order.id();if(p.capturedAt==null)status(p,p.reservationExpiresAt.isAfter(now())?PaymentStatus.PENDING:PaymentStatus.EXPIRED,"PROVIDER_ORDER_ATTACHED");ops.findByPaymentIdAndOperationType(id,"INITIATE").ifPresent(o->{o.status=OperationStatus.SUCCEEDED;o.responseStatus=201;o.responseSnapshot=p.paymentNumber+"|"+p.providerOrderId+"|"+p.amountMinor+"|"+p.currency+"|"+keyId;o.updatedAt=now();});return view(p);}
 @Transactional public void observe(long id,PaymentRef r){
  var p=lock(id);if(!Objects.equals(p.providerOrderId,r.orderId())||p.amountMinor!=r.amount()||!p.currency.equals(r.currency()))throw PaymentException.conflict("Provider payment mismatch");
  if(r.captured()&&Set.of("captured","refunded").contains(r.status())){
   if(p.providerPaymentId!=null&&!p.providerPaymentId.equals(r.id()))throw PaymentException.conflict("Conflicting provider payment reference");
   if(p.capturedAt==null){p.providerPaymentId=r.id();p.capturedAt=now();status(p,PaymentStatus.SUCCESS,"PROVIDER_CAPTURE_VERIFIED");p.settlementStatus=r.refunded()>0?SettlementStatus.RECOVERY_REQUIRED:SettlementStatus.PENDING;p.recoveryReason=r.refunded()>0?"EXTERNAL_REFUND_REVIEW":null;p.nextAttemptAt=now();
    paymentEvent(p,r,"PaymentSucceeded");
   }
  }else if(p.capturedAt==null){
   // A verified failed attempt is durable as an event, not a terminal order failure.
   if("failed".equals(r.status())&&!r.captured())paymentEvent(p,r,"PaymentFailed");
if(!p.reservationExpiresAt.isAfter(now()))status(p,PaymentStatus.EXPIRED,"RESERVATION_DEADLINE");else if("authorized".equals(r.status())&&p.status!=PaymentStatus.AUTHORIZED)status(p,PaymentStatus.AUTHORIZED,"PROVIDER_AUTHORIZED");}
 }
 private void paymentEvent(Payment p,PaymentRef r,String type){
  UUID id=UUID.nameUUIDFromBytes(("s9:"+p.paymentNumber+":"+r.id()+":"+type).getBytes(java.nio.charset.StandardCharsets.UTF_8));
  eventOutbox.append(id,paymentTopic,type,p.paymentNumber,p.orderNumber,p.orderNumber,
    Map.of("orderNumber",p.orderNumber,"paymentNumber",p.paymentNumber,"customerId",p.customerId,"amount",p.amount.toPlainString(),
      "currency",p.currency,"outcome",type.equals("PaymentSucceeded")?"CAPTURE_VERIFIED":"ATTEMPT_FAILED"));
 }
 @Transactional public View settlement(long id,String token,String result){
  var p=claimed(id,token);if(p.capturedAt==null)throw PaymentException.conflict("Capture not verified");
  if(p.settlementStatus==SettlementStatus.COMPLETED||p.settlementStatus==SettlementStatus.REFUND_COMPLETED)return view(p);
  switch(result){case "COMPLETED"->p.settlementStatus=SettlementStatus.COMPLETED;case "REFUND_REQUIRED"->p.settlementStatus=SettlementStatus.REFUND_REQUIRED;case "PENDING"->p.settlementStatus=SettlementStatus.CONFIRMING_ORDER;default->throw PaymentException.unavailable("Unrecognized settlement response");}
  meters.counter("payment.settlement.result","result",result).increment();p.updatedAt=now();return view(p);
 }
 @Transactional public void expired(long id,String token){var p=claimed(id,token);if(p.capturedAt==null&&!p.reservationExpiresAt.isAfter(now()))status(p,PaymentStatus.EXPIRED,"RESERVATION_DEADLINE");}
 @Transactional public void finish(long id,String token,boolean failed){var p=claimed(id,token);p.claimToken=null;p.leaseUntil=null;p.updatedAt=now();
  if(failed){p.retries++;if(p.capturedAt==null&&p.status!=PaymentStatus.EXPIRED&&p.providerOrderId==null)status(p,PaymentStatus.RECOVERY_REQUIRED,"PROVIDER_OUTCOME_UNKNOWN");}
  if(p.settlementStatus==SettlementStatus.COMPLETED||p.settlementStatus==SettlementStatus.REFUND_COMPLETED||(!p.providerCreationStarted&&p.status==PaymentStatus.EXPIRED))p.nextAttemptAt=null;else p.nextAttemptAt=retry(failed?p.retries:0);
 }
 @Transactional public void wake(long id){var p=lock(id);if(p.settlementStatus!=SettlementStatus.COMPLETED&&p.settlementStatus!=SettlementStatus.REFUND_COMPLETED)p.nextAttemptAt=now();}
 @Transactional(readOnly=true) public List<Long> due(){return payments.due(now(),PageRequest.of(0,settings.batchSize()));}
 private Refund makeRefund(Payment p,long amount,String reason,String actor,String key,String fp){
  if(p.capturedAt==null||p.providerPaymentId==null||!Set.of(SettlementStatus.COMPLETED,SettlementStatus.REFUND_REQUIRED).contains(p.settlementStatus))throw PaymentException.conflict("Payment not eligible for refund");
  if(amount<=0||amount>p.amountMinor-p.refundCommittedMinor)throw PaymentException.conflict("Insufficient refundable balance");
  p.refundCommittedMinor+=amount;p.updatedAt=now();var r=refunds.saveAndFlush(new Refund(PaymentRules.number("REF"),p,amount,reason,actor,now()));
  ops.saveAndFlush(new PaymentOperation(actor,"REFUND",key,fp,p.id,r.id,now()));history.save(new PaymentHistory(p.id,r.id,null,r.status.name(),reason,actor,now()));return r;
 }
 @Transactional public long requestRefund(String n,long actor,String key,String fp,long amount,String reason){
  String a="ADMIN:"+actor;var replay=op(a,"REFUND",key,fp);if(replay.isPresent())return replay.get().refundId();
  var p=lock(byNumber(n).id);replay=op(a,"REFUND",key,fp);if(replay.isPresent())return replay.get().refundId();return makeRefund(p,amount,reason,a,key,fp).id;
 }
 @Transactional public Optional<Long> automaticRefund(long id,String token){
  var p=claimed(id,token);if(p.settlementStatus!=SettlementStatus.REFUND_REQUIRED)return Optional.empty();
  String key=PaymentRules.hash(p.paymentNumber);var replay=op("SYSTEM","REFUND",key,key);
  if(replay.isPresent())return Optional.of(replay.get().refundId());
  if(p.refundCommittedMinor>0)return Optional.empty();return Optional.of(makeRefund(p,p.amountMinor,"ORDER_NOT_FULFILLABLE","SYSTEM",key,key).id);
 }
 private Payment refundPayment(long id){return lock(refunds.paymentId(id).orElseThrow(()->PaymentException.missing("Refund not found")));}
 private Refund lockRefund(long id){return refunds.lock(id).orElseThrow(()->PaymentException.missing("Refund not found"));}
 private Refund claimedRefund(long id,String token){var r=lockRefund(id);if(token==null||!Objects.equals(token,r.claimToken))throw PaymentException.conflict("Refund work lease lost");return r;}
 @Transactional(readOnly=true) public RefundView refundRead(long id){var p=payments.findById(refunds.paymentId(id).orElseThrow(()->PaymentException.missing("Refund not found"))).orElseThrow();return view(refunds.findById(id).orElseThrow(),p);}
 @Transactional(readOnly=true) public List<RefundView> refundList(String n,long customer,boolean admin){var p=byNumber(n);if(!admin&&p.customerId!=customer)throw PaymentException.missing("Payment not found");return refunds.findByPayment_IdOrderByIdAsc(p.id).stream().map(r->view(r,p)).toList();}
 @Transactional public Optional<RefundView> claimRefund(long id){var p=refundPayment(id);var r=lockRefund(id);if(r.nextAttemptAt==null||r.nextAttemptAt.isAfter(now())||(r.leaseUntil!=null&&r.leaseUntil.isAfter(now())))return Optional.empty();r.claimToken=UUID.randomUUID().toString();r.leaseUntil=now().plusSeconds(settings.leaseSeconds());return Optional.of(view(r,p));}
 @Transactional public boolean startRefund(long id,String token){var p=refundPayment(id);var r=claimedRefund(id,token);if(r.providerCreationStarted)return false;r.providerCreationStarted=true;refundStatus(p,r,RefundStatus.PROCESSING,"REFUND_PROVIDER_INTENT");return true;}
 @Transactional public RefundView observeRefund(long id,String token,RefundRef ref){
  var p=refundPayment(id);var r=claimedRefund(id,token);
  if(!p.providerPaymentId.equals(ref.paymentId())||!r.refundNumber.equals(ref.receipt())||r.amountMinor!=ref.amount()||(r.providerRefundId!=null&&!r.providerRefundId.equals(ref.id())))throw PaymentException.conflict("Provider refund mismatch");
  r.providerRefundId=ref.id();
  if(r.status==RefundStatus.PROCESSED||r.status==RefundStatus.FAILED)return view(r,p);
  if("processed".equals(ref.status())){refundStatus(p,r,RefundStatus.PROCESSED,"PROVIDER_REFUND_PROCESSED");r.completedAt=now();p.refundedMinor+=r.amountMinor;p.refundedAmount=PaymentRules.major(p.refundedMinor);status(p,p.refundedMinor==p.amountMinor?PaymentStatus.REFUNDED:PaymentStatus.PARTIALLY_REFUNDED,"REFUND_VERIFIED");if(p.refundedMinor==p.amountMinor&&p.settlementStatus==SettlementStatus.REFUND_REQUIRED)p.settlementStatus=SettlementStatus.REFUND_COMPLETED;}
  else if("failed".equals(ref.status())){refundStatus(p,r,RefundStatus.FAILED,"PROVIDER_REFUND_FAILED");p.refundCommittedMinor-=r.amountMinor;if(p.settlementStatus==SettlementStatus.REFUND_REQUIRED)p.recoveryReason="AUTO_REFUND_FAILED";}
  else if("pending".equals(ref.status()))refundStatus(p,r,RefundStatus.PROCESSING,"PROVIDER_REFUND_PENDING");
  else throw PaymentException.unavailable("Unrecognized refund state");
  ops.findByRefundId(id).ifPresent(o->{o.status=r.status==RefundStatus.PROCESSED?OperationStatus.SUCCEEDED:r.status==RefundStatus.FAILED?OperationStatus.FAILED:OperationStatus.PROCESSING;o.responseSnapshot=r.refundNumber+"|"+r.status.name()+"|"+r.amountMinor;o.responseStatus=r.status==RefundStatus.PROCESSED?200:202;o.updatedAt=now();});return view(r,p);
 }
 @Transactional public void notified(long id,String token){refundPayment(id);var r=claimedRefund(id,token);r.orderNotified=true;}
 @Transactional public void finishRefund(long id,String token,boolean failed){var p=refundPayment(id);var r=claimedRefund(id,token);r.claimToken=null;r.leaseUntil=null;r.updatedAt=now();if(failed){r.retries++;if(r.status!=RefundStatus.PROCESSED&&r.status!=RefundStatus.FAILED)refundStatus(p,r,RefundStatus.RECOVERY_REQUIRED,"REFUND_OUTCOME_UNKNOWN");}
  r.nextAttemptAt=r.status==RefundStatus.FAILED||(r.status==RefundStatus.PROCESSED&&r.orderNotified)?null:retry(failed?r.retries:0);}
 @Transactional(readOnly=true) public List<Long> dueRefunds(){return refunds.due(now(),PageRequest.of(0,settings.batchSize()));}
 @Transactional public List<Long> wakeRefunds(long paymentId,String providerRefundId){var p=lock(paymentId);List<Long> ids=new ArrayList<>();for(var row:refunds.findByPayment_IdOrderByIdAsc(p.id)){if(row.providerRefundId==null||Objects.equals(row.providerRefundId,providerRefundId)){var r=lockRefund(row.id);if(r.status!=RefundStatus.FAILED&&!(r.status==RefundStatus.PROCESSED&&r.orderNotified)){r.nextAttemptAt=now();ids.add(r.id);}}}return ids;}
 @Transactional public long event(String event,String type,String hash,String order,String payment,String refund){
  var existing=events.findByProviderEventId(event);if(existing.isPresent()){meters.counter("payment.webhook.duplicate").increment();if(!existing.get().payloadHash.equals(hash))throw PaymentException.conflict("Event ID content mismatch");return existing.get().id;}
  return events.saveAndFlush(new WebhookEvent(event,type,hash,order,payment,refund,now())).id;
 }
 @Transactional public Optional<Event> claimEvent(long id){var e=events.lock(id).orElseThrow();if(e.nextRetryAt==null||e.nextRetryAt.isAfter(now())||(e.leaseUntil!=null&&e.leaseUntil.isAfter(now())))return Optional.empty();e.claimToken=UUID.randomUUID().toString();e.leaseUntil=now().plusSeconds(settings.leaseSeconds());return Optional.of(new Event(e.id,e.eventType,e.providerOrderId,e.providerPaymentId,e.providerRefundId,e.claimToken));}
 @Transactional public void finishEvent(long id,String token,EventStatus status){var e=events.lock(id).orElseThrow();if(!Objects.equals(token,e.claimToken))return;e.claimToken=null;e.leaseUntil=null;e.processingStatus=status;if(status==EventStatus.RETRY){e.retryCount++;e.nextRetryAt=retry(e.retryCount);}else{e.processedAt=now();e.nextRetryAt=null;}}
 @Transactional(readOnly=true) public List<Long> dueEvents(){return events.due(now(),PageRequest.of(0,settings.batchSize()));}
}
