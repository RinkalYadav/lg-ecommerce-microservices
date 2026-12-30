package com.lg.ecommerce.order.orchestration;
import com.lg.ecommerce.order.client.InventoryClient;
import com.lg.ecommerce.order.config.OrderSettings;
import com.lg.ecommerce.order.dto.*;
import com.lg.ecommerce.order.entity.*;
import com.lg.ecommerce.order.enums.*;
import com.lg.ecommerce.order.exception.OrderException;
import com.lg.ecommerce.order.mapper.OrderMapper;
import com.lg.ecommerce.order.repository.*;
import com.lg.ecommerce.order.service.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import io.micrometer.core.instrument.MeterRegistry;
import tools.jackson.databind.ObjectMapper;
@Service
public class OrderTransactions {
 private final com.lg.ecommerce.order.events.OutboxWriter eventOutbox;
 @org.springframework.beans.factory.annotation.Value("${events.topic.orders:lg.orders.v1}") private String orderTopic;
 private final OrderRepository orders;private final OperationRepository operations;private final OrderSettings settings;private final Clock clock;private final ObjectMapper json;private final MeterRegistry meters;
 public OrderTransactions(OrderRepository orders,OperationRepository operations,OrderSettings settings,Clock clock,ObjectMapper json,MeterRegistry meters,com.lg.ecommerce.order.events.OutboxWriter eventOutbox){
  this.eventOutbox=eventOutbox;this.orders=orders;this.operations=operations;this.settings=settings;this.clock=clock;this.json=json;this.meters=meters;
 }
 public record Existing(long id,OperationReply reply,boolean processing){}
 private Instant now(){return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);}
 private CustomerOrder lock(long id){return orders.lock(id).orElseThrow(()->OrderException.missing("Order not found"));}
 private CustomerOrder owned(String number,long customer){return orders.findByOrderNumberAndCustomerId(number,customer).orElseThrow(()->OrderException.missing("Order not found"));}
 private void change(CustomerOrder o,OrderStatus next,String reason,ActorType actor,Long actorId){
  OrderStateMachine.require(o.status,next,o.workAction);var previous=o.status;o.status=next;var at=now();o.touch(at);
  o.history.add(new OrderStatusHistory(o,previous,next,reason,actor,actorId,at));
  afterCommit("order.transitions","status",next.name());
 }
 private void afterCommit(String name,String tag,String value){
  TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){@Override public void afterCommit(){meters.counter(name,tag,value).increment();}});
 }
 private OperationReply reply(int code,CustomerOrder o,String msg){return new OperationReply(code,json.writeValueAsString(OrderMapper.checkout(o,msg)));}
 private OperationReply processing(CustomerOrder o){return reply(202,o,"Order operation processing; retry or retrieve order");}
 private OrderOperation operation(CustomerOrder o){return operations.findByOrder_Id(o.id).orElseThrow(()->new IllegalStateException("Missing order operation"));}
 private OperationReply checkoutResult(CustomerOrder o,OrderOperation op){
  if(op.operationStatus==OperationStatus.PROCESSING||o.workAction!=null)return processing(o);
  // A successful historical checkout may have been cancelled or expired since its original 201 result.
  if(op.operationStatus==OperationStatus.SUCCEEDED&&o.status!=OrderStatus.PENDING_PAYMENT)return reply(200,o,"Existing order; no new reservation created");
  if(op.responseStatus==null||op.responseSnapshot==null)throw new IllegalStateException("Missing checkout result");
  return new OperationReply(op.responseStatus,op.responseSnapshot);
 }
 @Transactional(readOnly=true)
 public Optional<Existing> existing(long customer,String hash,String fingerprint){
  return operations.findByCustomerIdAndOperationTypeAndIdempotencyKeyHash(customer,"CHECKOUT",hash).map(op->{
   if(!op.requestFingerprint.equals(fingerprint))throw OrderException.conflict("Idempotency-Key used with different request");
   meters.counter("order.idempotency.replays").increment();
   return new Existing(op.order.id,checkoutResult(op.order,op),op.order.workAction!=null);
  });
 }
 @Transactional
 public long accept(long customer,String hash,String fingerprint,CheckoutSnapshot s){
  if(orders.findByCustomerIdAndSourceCartIdAndSourceCartVersion(customer,s.cartId(),s.version()).isPresent())throw OrderException.conflict("Cart version already checked out; refresh or change cart before retrying");
  var now=now();var o=new CustomerOrder(OrderKeys.number(now),customer,s.cartId(),s.version(),s.amount(),s.currency(),new DeliveryAddress(s.address()),now);
  for(var l:s.lines()){
   o.items.add(new OrderItem(o,l.productId(),l.sellerId(),l.name(),l.sku(),l.quantity(),l.price(),s.currency()));
   o.reservations.add(new OrderReservation(o,l.productId(),l.quantity(),OrderKeys.reference(o.orderNumber,l.productId()),now));
  }
  change(o,OrderStatus.RESERVING_STOCK,"RESERVATION_STARTED",ActorType.SYSTEM,null);
  orders.saveAndFlush(o);operations.saveAndFlush(new OrderOperation(o,hash,fingerprint,now));
  afterCommit("order.checkout.accepted","result","accepted");
  return o.id;
 }
 @Transactional(readOnly=true)
 public OperationReply checkoutReply(long id){var o=orders.findById(id).orElseThrow(()->OrderException.missing("Order not found"));return checkoutResult(o,operation(o));}
 @Transactional
 public long requestCancel(long customer,String number){
  var o=orders.lockOwned(number,customer).orElseThrow(()->OrderException.missing("Order not found"));
  if(o.status==OrderStatus.CANCELLED||(o.workAction==WorkAction.CANCEL&&(o.status==OrderStatus.CANCELLING||o.status==OrderStatus.RECOVERY_REQUIRED)))return o.id;
  if(o.status!=OrderStatus.PENDING_PAYMENT||o.reservationExpiresAt==null||!o.reservationExpiresAt.isAfter(now()))throw OrderException.conflict("Order cannot be cancelled in its current state");
  o.workAction=WorkAction.CANCEL;o.nextAttemptAt=now();o.retries=0;change(o,OrderStatus.CANCELLING,"CUSTOMER_CANCELLED",ActorType.CUSTOMER,customer);
  return o.id;
 }
 @Transactional(readOnly=true)
 public OperationReply cancelReply(long id){var o=orders.findById(id).orElseThrow(()->OrderException.missing("Order not found"));
  return o.status==OrderStatus.CANCELLED?reply(200,o,"Order cancelled and stock reservations released"):processing(o);
 }
 @Transactional
 public boolean requestExpiry(long id){
  var o=lock(id);if(o.status!=OrderStatus.PENDING_PAYMENT||o.reservationExpiresAt==null||o.reservationExpiresAt.isAfter(now()))return false;
  o.workAction=WorkAction.EXPIRE;o.nextAttemptAt=now();o.retries=0;change(o,OrderStatus.EXPIRING,"RESERVATION_DEADLINE",ActorType.SYSTEM,null);return true;
 }
 // Not exposed by a controller. Called only by a future verified payment adapter, tested via package-local boundary.
 @Transactional
 public long beginConfirmation(String number,java.math.BigDecimal amount,String currency){
  var o=orders.lockNumber(number).orElseThrow(()->OrderException.missing("Order not found"));
  if(o.workAction==WorkAction.CONFIRM||o.status==OrderStatus.CONFIRMED){if(o.totalAmount.compareTo(amount)!=0||!o.currency.equals(currency))throw OrderException.conflict("Payment evidence mismatch");return o.id;}
  if(o.status!=OrderStatus.PENDING_PAYMENT||o.reservationExpiresAt==null||!o.reservationExpiresAt.isAfter(now())||
     o.totalAmount.compareTo(amount)!=0||!o.currency.equals(currency))throw OrderException.conflict("Payment confirmation not applicable");
  o.paymentStatus=PaymentStatus.SUCCESS;o.workAction=WorkAction.CONFIRM;o.nextAttemptAt=now();o.retries=0;
  change(o,OrderStatus.CONFIRMING,"TRUSTED_PAYMENT_VERIFIED",ActorType.TRUSTED_PAYMENT,null);return o.id;
 }
 @Transactional
 public CaptureResult expirePayment(String number){
  var o=orders.lockNumber(number).orElseThrow(()->OrderException.missing("Order not found"));
  if(o.status==OrderStatus.PENDING_PAYMENT&&o.reservationExpiresAt!=null&&!o.reservationExpiresAt.isAfter(now())){
   o.workAction=WorkAction.EXPIRE;o.nextAttemptAt=now();o.retries=0;change(o,OrderStatus.EXPIRING,"RESERVATION_DEADLINE",ActorType.SYSTEM,null);return new CaptureResult(o.id,"PENDING");
  }return new CaptureResult(o.id,o.status.name());
 }
 public record PaymentContext(String orderNumber,long customerId,java.math.BigDecimal amount,String currency,OrderStatus status,PaymentStatus paymentStatus,
  Instant reservationExpiresAt,String acceptedPaymentNumber,boolean activeHolds,String cartCleanupResult){}
 public record CaptureResult(long id,String result){}
 private PaymentContext context(CustomerOrder o){return new PaymentContext(o.orderNumber,o.customerId,o.totalAmount,o.currency,o.status,o.paymentStatus,o.reservationExpiresAt,o.acceptedPaymentNumber,
  o.status==OrderStatus.PENDING_PAYMENT&&o.reservationExpiresAt!=null&&o.reservationExpiresAt.isAfter(now())&&!o.reservations.isEmpty()&&o.reservations.stream().allMatch(r->r.reservationStatus==ReservationState.RESERVED&&r.expiresAt!=null&&r.expiresAt.isAfter(now())),o.cartCleanupResult);}
 @Transactional(readOnly=true)
 public PaymentContext paymentContext(String number){return context(orders.findByOrderNumber(number).orElseThrow(()->OrderException.missing("Order not found")));}
 @Transactional
 public CaptureResult acceptCapture(String number,String paymentNumber,long customer,java.math.BigDecimal amount,String currency){
  var o=orders.lockNumber(number).orElseThrow(()->OrderException.missing("Order not found"));
  if(o.customerId!=customer||o.totalAmount.compareTo(amount)!=0||!o.currency.equals(currency))throw OrderException.conflict("Payment evidence mismatch");
  if(o.acceptedPaymentNumber!=null){
   if(!o.acceptedPaymentNumber.equals(paymentNumber))return new CaptureResult(o.id,"REFUND_REQUIRED");
   return new CaptureResult(o.id,o.status==OrderStatus.CONFIRMED?"COMPLETED":"PENDING");
  }
  if(!context(o).activeHolds())return new CaptureResult(o.id,"REFUND_REQUIRED");
  o.acceptedPaymentNumber=paymentNumber;o.paymentStatus=PaymentStatus.SUCCESS;o.workAction=WorkAction.CONFIRM;o.nextAttemptAt=now();o.retries=0;
  change(o,OrderStatus.CONFIRMING,"TRUSTED_PAYMENT_VERIFIED",ActorType.TRUSTED_PAYMENT,null);
  return new CaptureResult(o.id,"PENDING");
 }
 @Transactional
 public String recordRefund(String number,String paymentNumber,long customer,java.math.BigDecimal total,String currency){
  var o=orders.lockNumber(number).orElseThrow(()->OrderException.missing("Order not found"));
  if(o.customerId!=customer||!o.currency.equals(currency)||total.signum()<=0||total.compareTo(o.totalAmount)>0)throw OrderException.conflict("Refund evidence mismatch");
  if(!Objects.equals(o.acceptedPaymentNumber,paymentNumber))return "NOT_ASSOCIATED";
  if(o.verifiedRefundAmount==null||total.compareTo(o.verifiedRefundAmount)>0){o.verifiedRefundAmount=total;o.paymentStatus=total.compareTo(o.totalAmount)==0?PaymentStatus.REFUNDED:PaymentStatus.PARTIALLY_REFUNDED;o.touch(now());}
  return "RECORDED";
 }
 public record CleanupContext(long id,long customerId,long cartId,long cartVersion,String orderNumber){}
 @Transactional(readOnly=true)
 public Optional<CleanupContext> cleanupContext(long id){return orders.findById(id).filter(o->o.status==OrderStatus.CONFIRMED&&o.acceptedPaymentNumber!=null&&o.cartCleanupResult==null).map(o->new CleanupContext(o.id,o.customerId,o.sourceCartId,o.sourceCartVersion,o.orderNumber));}
 @Transactional
 public void cleanupComplete(long id,String result){var o=lock(id);if(o.status==OrderStatus.CONFIRMED&&o.cartCleanupResult==null&&Set.of("CLEARED","SKIPPED_VERSION").contains(result)){o.cartCleanupResult=result;o.touch(now());}}
 @Transactional
 public Optional<String> claim(long id){
  var o=lock(id);var time=now();
  if(o.workAction==null||(o.leaseUntil!=null&&o.leaseUntil.isAfter(time))||(o.nextAttemptAt!=null&&o.nextAttemptAt.isAfter(time)))return Optional.empty();
  if(o.status==OrderStatus.RECOVERY_REQUIRED)change(o,OrderStateMachine.active(o.workAction),"RECOVERY_RESUMED",ActorType.SYSTEM,null);
  if(o.status!=OrderStateMachine.active(o.workAction))throw new IllegalStateException("Work state mismatch");
  o.claimToken=UUID.randomUUID().toString();o.leaseUntil=time.plusSeconds(settings.leaseSeconds());o.touch(time);
  return Optional.of(o.claimToken);
 }
 private CustomerOrder claimed(long id,String token){
  var o=lock(id);
  if(o.workAction==null||!Objects.equals(token,o.claimToken))throw new LostClaimException();
  return o;
 }
 private void renew(CustomerOrder o){var time=now();o.leaseUntil=time.plusSeconds(settings.leaseSeconds());o.touch(time);}
 private void compensate(CustomerOrder o,String code){o.failureCode=code;o.workAction=WorkAction.COMPENSATE;change(o,OrderStatus.COMPENSATING,code,ActorType.SYSTEM,null);}
 @Transactional
 public WorkSnapshot next(long id,String token){
  var o=claimed(id,token);renew(o);
  if(o.workAction==WorkAction.RESERVE&&o.reservations.stream().anyMatch(r->r.expiresAt!=null&&!r.expiresAt.isAfter(now())))compensate(o,"RESERVATION_EXPIRED_DURING_CHECKOUT");
  return new WorkSnapshot(o.id,o.customerId,o.workAction,token,o.reservations.stream().map(r->new WorkSnapshot.Line(r.id,r.productId,r.quantity,r.referenceId,r.reservationId,r.reservationStatus,r.expiresAt)).toList());
 }
 private OrderReservation row(CustomerOrder o,long local){return o.reservations.stream().filter(r->r.id==local).findFirst().orElseThrow(()->new IllegalStateException("Missing reservation intent"));}
 @Transactional
 public void discovered(long id,String token,long local,InventoryClient.Reservation remote){
  var o=claimed(id,token);var r=row(o,local);
  if(r.reservationStatus!=ReservationState.INTENT||r.reservationId!=null)throw new LostClaimException();
  r.reservationId=remote.reservationId().toString();r.expiresAt=remote.expiry();r.reservationStatus=ReservationState.DISCOVERED;r.updatedAt=now();renew(o);
 }
 @Transactional
 public void sealed(long id,String token,long local){
  var o=claimed(id,token);var r=row(o,local);
  if(o.workAction==WorkAction.RESERVE||o.workAction==WorkAction.CONFIRM||r.reservationStatus!=ReservationState.INTENT||r.reservationId!=null)throw new LostClaimException();
  r.reservationStatus=ReservationState.NO_HOLD;r.updatedAt=now();renew(o);
 }
 @Transactional
 public void observe(long id,String token,long local,InventoryClient.Reservation remote){
  var o=claimed(id,token);var r=row(o,local);
  if(!Objects.equals(r.reservationId,remote.reservationId().toString()))throw new IllegalStateException("Reservation identity mismatch");
  var state=ReservationState.valueOf(remote.status());
  r.reservationStatus=state;r.expiresAt=remote.expiry();r.updatedAt=now();renew(o);
  if(o.workAction==WorkAction.RESERVE&&state!=ReservationState.RESERVED)compensate(o,"RESERVATION_NOT_ACTIVE");
 }
 @Transactional
 public void reservationRejected(long id,String token){var o=claimed(id,token);if(o.workAction!=WorkAction.RESERVE)throw new LostClaimException();compensate(o,"STOCK_CONFLICT");renew(o);afterCommit("order.stock.conflicts","result","rejected");}
 @Transactional
 public boolean finish(long id,String token){
  var o=claimed(id,token);var action=o.workAction;
  if(action==WorkAction.RESERVE){
   if(o.reservations.isEmpty()||o.reservations.stream().anyMatch(r->r.reservationStatus!=ReservationState.RESERVED||r.expiresAt==null))throw new IllegalStateException("Incomplete reservation");
   o.reservationExpiresAt=o.reservations.stream().map(r->r.expiresAt).min(Instant::compareTo).orElseThrow();
   if(!o.reservationExpiresAt.isAfter(now())){compensate(o,"RESERVATION_EXPIRED_DURING_CHECKOUT");return false;}
  }else if(action==WorkAction.CONFIRM){
   if(o.reservations.stream().anyMatch(r->r.reservationStatus!=ReservationState.CONFIRMED))throw new IllegalStateException("Incomplete confirmation");
  }else if(o.reservations.stream().anyMatch(r->!Set.of(ReservationState.RELEASED,ReservationState.EXPIRED,ReservationState.NO_HOLD).contains(r.reservationStatus)))throw new IllegalStateException("Unresolved stock hold");
  change(o,OrderStateMachine.terminal(action),"WORK_COMPLETED",ActorType.SYSTEM,null);
  if(action==WorkAction.CANCEL)o.cancelledAt=now();
  if(action==WorkAction.RESERVE||action==WorkAction.COMPENSATE){
   var op=operation(o);op.operationStatus=action==WorkAction.RESERVE?OperationStatus.SUCCEEDED:OperationStatus.FAILED;
   var result=reply(action==WorkAction.RESERVE?201:409,o,action==WorkAction.RESERVE?"Order created. Stock reserved pending payment.":"Checkout failed; all reservation holds resolved. Refresh cart before retrying.");
   op.responseStatus=result.status();op.responseSnapshot=result.json();op.updatedAt=now();
   afterCommit("order.checkout.result","result",action==WorkAction.RESERVE?"success":"failure");
  }
  if(action==WorkAction.RESERVE||action==WorkAction.CONFIRM||action==WorkAction.CANCEL||action==WorkAction.EXPIRE){
   String type=switch(action){case RESERVE->"OrderCreated";case CONFIRM->"OrderConfirmed";case CANCEL->"OrderCancelled";case EXPIRE->"OrderExpired";default->throw new IllegalStateException();};
   eventOutbox.append(UUID.randomUUID(),orderTopic,type,o.orderNumber,o.orderNumber,o.orderNumber,
      Map.of("orderNumber",o.orderNumber,"customerId",o.customerId,"amount",o.totalAmount.toPlainString(),"currency",o.currency,"status",o.status.name()));
  }
  o.workAction=null;o.claimToken=null;o.leaseUntil=null;o.nextAttemptAt=null;o.retries=0;return true;
 }
 @Transactional
 public void recover(long id,String token,String safeReason){
  var o=claimed(id,token);
  if(o.status!=OrderStatus.RECOVERY_REQUIRED)change(o,OrderStatus.RECOVERY_REQUIRED,safeReason,ActorType.SYSTEM,null);
  o.retries=Math.min(o.retries+1,1000000);long delay=Math.min(300L,settings.retrySeconds()*(1L<<Math.min(o.retries-1,6)));
  o.claimToken=null;o.leaseUntil=null;o.nextAttemptAt=now().plusSeconds(delay);
  afterCommit("order.recovery.failures","action",o.workAction.name());
 }
 @Transactional
 public void yield(long id,String token){var o=claimed(id,token);o.claimToken=null;o.leaseUntil=null;o.nextAttemptAt=now();o.touch(now());}
}
