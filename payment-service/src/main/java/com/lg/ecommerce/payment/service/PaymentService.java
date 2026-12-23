package com.lg.ecommerce.payment.service;
import com.lg.ecommerce.payment.client.OrderClient;
import com.lg.ecommerce.payment.exception.PaymentException;
import com.lg.ecommerce.payment.provider.PaymentGateway;
import com.lg.ecommerce.payment.enums.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.*;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
@Service
public class PaymentService{
 public record Reply(String paymentNumber,String orderNumber,String provider,String providerOrderId,String providerKeyId,BigDecimal amount,long amountMinor,String currency,PaymentStatus status,SettlementStatus settlementStatus,BigDecimal refundedAmount,BigDecimal remainingRefundable,Instant createdAt,Instant updatedAt,Instant capturedAt){}
 public record RefundReply(String refundNumber,String paymentNumber,BigDecimal amount,String currency,String reasonCode,RefundStatus status,Instant createdAt,Instant completedAt){}
 private final PaymentTx tx;private final PaymentGateway gateway;private final OrderClient orders;private final PaymentWorker worker;private final io.micrometer.core.instrument.MeterRegistry meters;
 public PaymentService(PaymentTx t,PaymentGateway g,OrderClient o,PaymentWorker w,io.micrometer.core.instrument.MeterRegistry m){tx=t;gateway=g;orders=o;worker=w;meters=m;}
 private void enabled(){if(!gateway.enabled())throw PaymentException.unavailable("Razorpay sandbox not enabled");}
 private Reply reply(PaymentTx.View p){return new Reply(p.paymentNumber(),p.orderNumber(),"RAZORPAY",p.providerOrderId(),gateway.keyId(),p.amount(),p.amountMinor(),p.currency(),p.status(),p.settlementStatus(),PaymentRules.major(p.refundedMinor()),PaymentRules.major(p.amountMinor()-p.committedMinor()),p.createdAt(),p.updatedAt(),p.capturedAt());}
 private RefundReply reply(PaymentTx.RefundView r){return new RefundReply(r.refundNumber(),r.payment().paymentNumber(),PaymentRules.major(r.amountMinor()),r.payment().currency(),r.reasonCode(),r.status(),r.createdAt(),r.completedAt());}
 public ResponseEntity<Reply> initiate(long customer,String key,String number){
  PaymentRules.order(number);String hash=PaymentRules.key(key),fp=PaymentRules.hash(number),actor="CUSTOMER:"+customer;
  var existing=tx.existing(actor,"INITIATE",hash,fp);long id;boolean replay=existing.isPresent();
  if(replay)id=existing.get().paymentId();else{
   enabled();var context=orders.context(number);if(context.customerId()!=customer)throw PaymentException.missing("Order not found");
   try{id=tx.initiate(customer,hash,fp,context);}catch(DataIntegrityViolationException e){id=tx.existing(actor,"INITIATE",hash,fp).orElseThrow(()->PaymentException.conflict("An active attempt already exists")).paymentId();replay=true;}
  }
  worker.drive(id);var p=tx.read(id);return ResponseEntity.status(p.providerOrderId()==null?202:replay?200:201).body(reply(p));
 }
 public ResponseEntity<Reply> verify(long customer,String n,String order,String payment,String sig){
  enabled();PaymentRules.payment(n);var p=tx.owned(n,customer);
  if(!PaymentRules.providerId(order,"order_")||!PaymentRules.providerId(payment,"pay_")||p.providerOrderId()==null||!p.providerOrderId().equals(order)||!gateway.verifyCheckout(p.providerOrderId(),payment,sig)){meters.counter("payment.signature.rejected","type","checkout").increment();throw PaymentException.bad("Invalid checkout evidence");}
  PaymentTx.match(p,gateway.fetchOrder(order));var evidence=gateway.fetchPayment(payment);if(!payment.equals(evidence.id()))throw PaymentException.conflict("Provider payment ID mismatch");tx.observe(p.id(),evidence);tx.wake(p.id());worker.drive(p.id());
  p=tx.read(p.id());return ResponseEntity.status(p.capturedAt()!=null&&(p.settlementStatus()==SettlementStatus.COMPLETED||p.settlementStatus()==SettlementStatus.REFUND_COMPLETED)?200:202).body(reply(p));
 }
 public Reply get(long customer,String n){PaymentRules.payment(n);return reply(tx.owned(n,customer));}
 public Map<String,Object> list(long customer,int page,int size,PaymentStatus status,String order,Instant from,Instant to,String sort){
  if(page<0||page>10000||size<1||size>50||(from!=null&&to!=null&&from.isAfter(to))||!Set.of("createdAt,asc","createdAt,desc").contains(sort))throw PaymentException.bad("Invalid pagination or filters");
  if(order!=null)PaymentRules.order(order);var dir=sort.endsWith("asc")?Sort.Direction.ASC:Sort.Direction.DESC;
  var result=tx.list(customer,status,order,from,to,PageRequest.of(page,size,Sort.by(dir,"createdAt","id"))).map(this::reply);
  return Map.of("content",result.getContent(),"pageNumber",page,"pageSize",size,"totalElements",result.getTotalElements(),"totalPages",result.getTotalPages(),"first",result.isFirst(),"last",result.isLast());
 }
 public ResponseEntity<RefundReply> refund(long admin,String n,String key,BigDecimal amount,String reason){
  enabled();PaymentRules.payment(n);long minor=PaymentRules.minor(amount,"INR");if(!Set.of("ADMIN_APPROVED","ORDER_EXPIRED_AFTER_CAPTURE","DUPLICATE_PAYMENT","ORDER_NOT_FULFILLABLE").contains(reason))throw PaymentException.bad("Unsupported refund reason");
  String hash=PaymentRules.key(key),fp=PaymentRules.hash(n+"|"+minor+"|"+reason),actor="ADMIN:"+admin;long id;
  try{id=tx.requestRefund(n,admin,hash,fp,minor,reason);}catch(DataIntegrityViolationException e){id=tx.existing(actor,"REFUND",hash,fp).orElseThrow(()->PaymentException.conflict("Concurrent refund request")).refundId();}
  worker.refund(id);var r=tx.refundRead(id);return ResponseEntity.status(r.status()==RefundStatus.PROCESSED?200:202).body(reply(r));
 }
 public List<RefundReply> refunds(String n,long customer,boolean admin){PaymentRules.payment(n);return tx.refundList(n,customer,admin).stream().map(this::reply).toList();}
 public RefundReply refund(String n,String r,long customer,boolean admin){PaymentRules.refund(r);return refunds(n,customer,admin).stream().filter(x->r.equals(x.refundNumber())).findFirst().orElseThrow(()->PaymentException.missing("Refund not found"));}
}
