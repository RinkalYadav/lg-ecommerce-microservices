package com.lg.ecommerce.payment.integration;
import com.lg.ecommerce.payment.client.OrderClient;
import com.lg.ecommerce.payment.enums.*;
import com.lg.ecommerce.payment.exception.PaymentException;
import com.lg.ecommerce.payment.provider.PaymentGateway.*;
import com.lg.ecommerce.payment.repository.*;
import com.lg.ecommerce.payment.service.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
abstract class AbstractPaymentCases{
 @Autowired PaymentTx tx;
 @Autowired PaymentRepository payments;
 @Autowired RefundRepository refunds;
 @Autowired OperationRepository operations;
 @Autowired WebhookRepository events;
 @Autowired HistoryRepository history;
 String number;
 @BeforeEach void reset(){history.deleteAll();operations.deleteAll();refunds.deleteAll();payments.deleteAll();events.deleteAll();number="LG-20261223-"+UUID.randomUUID().toString().toUpperCase(Locale.ROOT);}
 OrderClient.Context context(){return new OrderClient.Context(number,1,new BigDecimal("100.00"),"INR","PENDING_PAYMENT","NOT_STARTED",Instant.now().plusSeconds(900),null,true,null);}
 long create(){return tx.initiate(1,"key","fp",context());}
 long capture(String settlement){long id=create();var p=tx.claim(id).orElseThrow();assertTrue(tx.start(id,p.claimToken()));assertFalse(tx.start(id,p.claimToken()));p=tx.attach(id,p.claimToken(),new OrderRef("order_mock",p.paymentNumber(),10000,"INR","created"),"rzp_test_mock");tx.observe(id,new PaymentRef("pay_mock","order_mock",10000,"INR","captured",true,0));tx.settlement(id,p.claimToken(),settlement);tx.finish(id,p.claimToken(),false);return id;}
 @Test void initiationReplayAndConflict(){long id=create();assertEquals(id,tx.initiate(1,"key","fp",context()));assertThrows(PaymentException.class,()->tx.initiate(1,"key","other",context()));assertThrows(PaymentException.class,()->tx.initiate(1,"different","fp",context()));assertEquals(1,payments.count());assertThrows(PaymentException.class,()->tx.owned(tx.read(id).paymentNumber(),2));}
 @Test void capturedMonotonic(){long id=capture("COMPLETED");tx.observe(id,new PaymentRef("pay_other","order_mock",10000,"INR","failed",false,0));assertEquals(PaymentStatus.SUCCESS,tx.read(id).status());assertThrows(PaymentException.class,()->tx.observe(id,new PaymentRef("pay_other","order_mock",10000,"INR","captured",true,0)));assertThrows(PaymentException.class,()->tx.observe(id,new PaymentRef("pay_mock","order_wrong",10000,"INR","captured",true,0)));}
 @Test void authorizedNotSuccessful(){long id=create();var p=tx.claim(id).orElseThrow();tx.start(id,p.claimToken());p=tx.attach(id,p.claimToken(),new OrderRef("order_mock",p.paymentNumber(),10000,"INR","created"),"rzp_test_mock");tx.observe(id,new PaymentRef("pay_mock","order_mock",10000,"INR","authorized",false,0));assertEquals(PaymentStatus.AUTHORIZED,tx.read(id).status());assertNull(tx.read(id).capturedAt());}
 @Test void refundCommitmentAndReplay(){var p=tx.read(capture("COMPLETED"));long id=tx.requestRefund(p.paymentNumber(),8,"k","f",6000,"ADMIN_APPROVED");assertEquals(id,tx.requestRefund(p.paymentNumber(),8,"k","f",6000,"ADMIN_APPROVED"));assertThrows(PaymentException.class,()->tx.requestRefund(p.paymentNumber(),8,"k2","f2",5000,"ADMIN_APPROVED"));var r=tx.claimRefund(id).orElseThrow();assertTrue(tx.startRefund(id,r.claimToken()));assertFalse(tx.startRefund(id,r.claimToken()));var ref=new RefundRef("rfnd_mock","pay_mock",r.refundNumber(),6000,"processed");tx.observeRefund(id,r.claimToken(),ref);tx.observeRefund(id,r.claimToken(),ref);assertEquals(6000,tx.read(p.id()).refundedMinor());assertEquals(PaymentStatus.PARTIALLY_REFUNDED,tx.read(p.id()).status());}
 @Test void concurrentInitiation()throws Exception{ExecutorService pool=Executors.newFixedThreadPool(2);try{CountDownLatch gate=new CountDownLatch(1);List<Future<Boolean>> futures=new ArrayList<>();for(int i=0;i<2;i++){String key="k"+i;futures.add(pool.submit(()->{gate.await();try{tx.initiate(1,key,key,context());return true;}catch(RuntimeException e){return false;}}));}gate.countDown();int successes=0;for(Future<Boolean> f:futures)if(f.get(15,TimeUnit.SECONDS))successes++;assertEquals(1,successes);assertEquals(1,payments.count());}finally{pool.shutdownNow();}}
 @Test void concurrentRefunds()throws Exception{var p=tx.read(capture("COMPLETED"));ExecutorService pool=Executors.newFixedThreadPool(2);try{CountDownLatch gate=new CountDownLatch(1);List<Future<Boolean>> futures=new ArrayList<>();for(int i=0;i<2;i++){String key="k"+i;futures.add(pool.submit(()->{gate.await();try{tx.requestRefund(p.paymentNumber(),8,key,key,6000,"ADMIN_APPROVED");return true;}catch(RuntimeException e){return false;}}));}gate.countDown();int successes=0;for(var f:futures)if(f.get(15,TimeUnit.SECONDS))successes++;assertEquals(1,successes);assertEquals(6000,tx.read(p.id()).committedMinor());assertEquals(1,refunds.count());}finally{pool.shutdownNow();}}
 @Test void durableEventDedup(){long id=tx.event("eventA","payment.captured","hashA","order_mock","pay_mock",null);assertEquals(id,tx.event("eventA","payment.captured","hashA","order_mock","pay_mock",null));assertThrows(PaymentException.class,()->tx.event("eventA","payment.captured","hashB","order_mock","pay_mock",null));assertEquals(1,events.count());}
 @Test void automaticRefund(){long id=create();var p=tx.claim(id).orElseThrow();tx.start(id,p.claimToken());p=tx.attach(id,p.claimToken(),new OrderRef("order_mock",p.paymentNumber(),10000,"INR","created"),"rzp_test_mock");tx.observe(id,new PaymentRef("pay_mock","order_mock",10000,"INR","captured",true,0));tx.settlement(id,p.claimToken(),"REFUND_REQUIRED");assertEquals(tx.automaticRefund(id,p.claimToken()),tx.automaticRefund(id,p.claimToken()));assertEquals(10000,tx.read(id).committedMinor());}

@Autowired com.lg.ecommerce.payment.events.OutboxRepository eventRows;
 @Test void verifiedPaymentFactsPersistAndDeduplicate(){
  long id=create();var p=tx.claim(id).orElseThrow();tx.start(id,p.claimToken());
  p=tx.attach(id,p.claimToken(),new OrderRef("order_mock",p.paymentNumber(),10000,"INR","created"),"rzp_test_mock");
  var failed=new PaymentRef("pay_failed","order_mock",10000,"INR","failed",false,0);
  tx.observe(id,failed);tx.observe(id,failed);
  assertNull(tx.read(id).capturedAt());
  var good=new PaymentRef("pay_captured","order_mock",10000,"INR","captured",true,0);
  tx.observe(id,good);tx.observe(id,good);
  String paymentNumber=p.paymentNumber();
  var facts=eventRows.findAll().stream().filter(x->paymentNumber.equals(x.aggregateId)).toList();
  assertEquals(2,facts.size());
  assertEquals(Set.of("PaymentSucceeded","PaymentFailed"),facts.stream().map(x->x.eventType).collect(java.util.stream.Collectors.toSet()));
  assertEquals(PaymentStatus.SUCCESS,tx.read(id).status());
  assertTrue(facts.stream().allMatch(x->x.messageKey.equals(number)&&"PENDING".equals(x.status)));
 }
}
