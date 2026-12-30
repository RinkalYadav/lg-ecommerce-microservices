package com.lg.ecommerce.order.integration;
import com.lg.ecommerce.order.dto.*;
import com.lg.ecommerce.order.enums.*;
import com.lg.ecommerce.order.orchestration.*;
import com.lg.ecommerce.order.service.OrderKeys;
import com.lg.ecommerce.order.exception.OrderException;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
public abstract class AbstractOrderConcurrencyCases extends OrderTestSupport {
 <T> List<T> parallel(List<Callable<T>> work)throws Exception{
  var pool=Executors.newFixedThreadPool(work.size());var ready=new CountDownLatch(work.size());var start=new CountDownLatch(1);
  try{var futures=new ArrayList<Future<T>>();for(var c:work)futures.add(pool.submit(()->{ready.countDown();if(!start.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Latch timeout");return c.call();}));
   assertTrue(ready.await(10,TimeUnit.SECONDS));start.countDown();var results=new ArrayList<T>();for(var f:futures)results.add(f.get(60,TimeUnit.SECONDS));return results;
  }finally{start.countDown();pool.shutdownNow();}
 }
 @Test void sameCheckoutKey()throws Exception{
  List<Integer> r = parallel(List.of(()->callStatus(()->checkout("same")),()->callStatus(()->checkout("same"))));
  assertTrue(r.stream().allMatch(s->s==201||s==202));assertEquals(1,orders.count());assertEquals(1,operations.count());assertEquals(1,RESERVE_MUTATIONS.get());assertEquals(2,held());
 }
 @Test void differentKeysSameCart()throws Exception{
  List<Integer> r = parallel(List.of(()->callStatus(()->checkout("one")),()->callStatus(()->checkout("two"))));
  assertEquals(1,Collections.frequency(r,201));assertEquals(1,Collections.frequency(r,409));assertEquals(1,orders.count());assertEquals(1,RESERVE_MUTATIONS.get());
 }
 @Test void uniqueNumbersAcrossCustomers()throws Exception{
  var a=principal(11,"a@example.test","CUSTOMER");var b=principal(12,"b@example.test","CUSTOMER");var req=request();
  var ids=parallel(List.of(()->number(service.checkout(a,req,"one")),()->number(service.checkout(b,req,"one"))));
  assertEquals(2,new HashSet<>(ids).size());assertEquals(2,orders.count());assertEquals(2,RESERVE_MUTATIONS.get());
 }
 @Test void concurrentCancel()throws Exception{
  String n=number(checkout("one"));List<Integer> r = parallel(List.of(()->callStatus(()->service.cancel(customer,n)),()->callStatus(()->service.cancel(customer,n))));
  assertTrue(r.stream().allMatch(s->s==200||s==202));assertEquals(OrderStatus.CANCELLED,state(n));assertEquals(1,RELEASE_MUTATIONS.get());assertEquals(0,held());
 }
 @Test void cancellationVersusExpiry()throws Exception{
  String n=number(checkout("one"));advance(901);long id=localId(n);
  parallel(List.of(()->{schedules.runExpiry();return 0;},()->callStatus(()->service.cancel(customer,n))));
  assertEquals(OrderStatus.EXPIRED,state(n));assertEquals(0,held());assertEquals(0,CONFIRM_MUTATIONS.get());
 }
 @Test void competingRecoveryWorkers()throws Exception{
  long id=persistOnly("one");var old=tx.claim(id).orElseThrow();advance(31);
  parallel(List.of(()->{worker.drive(id);return 0;},()->{worker.drive(id);return 0;}));
  assertEquals(1,RESERVE_MUTATIONS.get());assertEquals(OrderStatus.PENDING_PAYMENT,orders.findById(id).orElseThrow().status);assertThrows(LostClaimException.class,()->tx.next(id,old));
 }
 @Test void staleClaimCannotUpdateState()throws Exception{
  long id=persistOnly("one");var first=tx.claim(id).orElseThrow();advance(31);var second=tx.claim(id).orElseThrow();
  assertNotEquals(first,second);assertThrows(LostClaimException.class,()->tx.reservationRejected(id,first));tx.yield(id,second);worker.drive(id);assertEquals(1,RESERVE_MUTATIONS.get());
 }
 @Test void databaseDuplicateOrderNumberRollsBack(){
  var first=checkout("collision");String n=number(first);var req=request();
  var duplicate=new com.lg.ecommerce.order.entity.CustomerOrder(n,99,999,9,req.expectedTotalAmount(),"INR",new com.lg.ecommerce.order.entity.DeliveryAddress(req.shippingAddress()),java.time.Instant.now());
  assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->orders.saveAndFlush(duplicate));
  assertEquals(1,orders.count());assertEquals(1,operations.count());assertEquals(1,reservations.count());assertEquals(1,RESERVE_MUTATIONS.get());
 }
 @Test void durableTextResponseReplay(){
  var r=checkout("replay");assertEquals(201,r.status());assertTrue(r.json().length()>255);
  var op=operations.findAll().get(0);assertEquals(r.json(),op.responseSnapshot);assertEquals(r,checkout("replay"));assertEquals(1,RESERVE_MUTATIONS.get());
 }

@org.springframework.beans.factory.annotation.Autowired com.lg.ecommerce.order.events.EventProcessor eventProcessor;
 @org.springframework.beans.factory.annotation.Autowired com.lg.ecommerce.order.events.ProcessedEventRepository eventReceipts;
 @org.springframework.beans.factory.annotation.Autowired com.lg.ecommerce.order.events.OutboxRepository eventRows;
 @org.springframework.beans.factory.annotation.Autowired com.lg.ecommerce.order.events.OutboxWriter eventWriter;
 @org.springframework.beans.factory.annotation.Autowired org.springframework.transaction.support.TransactionTemplate eventTransactions;
 @Test void concurrentKafkaDuplicateIsAtomic()throws Exception{
  String id=UUID.randomUUID().toString();
  String payload=JSON.writeValueAsString(Map.of("eventId",id,"eventType","PRODUCER_TEST","message","concurrency","timestamp",java.time.Instant.now().toString()));
  var record=new org.apache.kafka.clients.consumer.ConsumerRecord<String,String>("lg160-producer-test",0,0,"key",payload);
  var outcomes=parallel(List.<Callable<Boolean>>of(()->{try{eventProcessor.learning(record);return true;}catch(RuntimeException e){for(Throwable t=e;t!=null;t=t.getCause()){if(t instanceof org.springframework.dao.DataIntegrityViolationException||t instanceof org.hibernate.exception.ConstraintViolationException)return false;}throw e;}},
    ()->{try{eventProcessor.learning(record);return true;}catch(RuntimeException e){for(Throwable t=e;t!=null;t=t.getCause()){if(t instanceof org.springframework.dao.DataIntegrityViolationException||t instanceof org.hibernate.exception.ConstraintViolationException)return false;}throw e;}}));
  assertTrue(outcomes.contains(true));
  eventProcessor.learning(record); // retry after a unique-key loser
  assertTrue(eventReceipts.findById("learning:"+id).isPresent());
  assertEquals(1,eventReceipts.findAll().stream().filter(x->x.eventId.equals(id)).count());
 }
 @Test void outboxRollbackAndFailedCheckoutDoesNotEmitOrderCreated(){
  UUID id=UUID.randomUUID();
  assertThrows(IllegalStateException.class,()->eventTransactions.executeWithoutResult(s->{
    eventWriter.append(id,"lg.orders.v1","OrderCreated","rollback","rollback","rollback",Map.of("test",true));
    throw new IllegalStateException("rollback");
  }));
  assertFalse(eventRows.existsByEventId(id.toString()));
  OUT_OF_STOCK.set(true);
  assertEquals(409,assertThrows(com.lg.ecommerce.order.exception.OrderException.class,()->checkout("s9-no-stock")).status());
  assertTrue(eventRows.findAll().stream().noneMatch(row->row.eventType.equals("OrderCreated")&&orders.findByOrderNumber(row.aggregateId).isPresent()));
 }
}
