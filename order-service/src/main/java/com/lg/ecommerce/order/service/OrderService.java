package com.lg.ecommerce.order.service;
import com.lg.ecommerce.order.dto.*;
import com.lg.ecommerce.order.exception.OrderException;
import com.lg.ecommerce.order.orchestration.*;
import com.lg.ecommerce.order.security.CustomerPrincipal;
import com.lg.ecommerce.order.repository.OrderRepository;
import com.lg.ecommerce.order.entity.CustomerOrder;
import com.lg.ecommerce.order.enums.OrderStatus;
import com.lg.ecommerce.order.mapper.OrderMapper;
import org.springframework.stereotype.Service;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.domain.*;
import io.micrometer.core.instrument.MeterRegistry;
import tools.jackson.databind.ObjectMapper;
import java.util.*;
import java.time.Instant;
@Service
public class OrderService {
 private final OrderTransactions tx;private final OrderWorker worker;private final CheckoutValidator validator;private final OrderRepository orders;private final ObjectMapper json;private final MeterRegistry meters;
 public OrderService(OrderTransactions tx,OrderWorker worker,CheckoutValidator validator,OrderRepository orders,ObjectMapper json,MeterRegistry meters){this.tx=tx;this.worker=worker;this.validator=validator;this.orders=orders;this.json=json;this.meters=meters;}
 public OperationReply checkout(CustomerPrincipal customer,CheckoutRequest req,String key){
  meters.counter("order.checkout.attempts").increment();
  var hash=OrderKeys.keyHash(key);var fingerprint=OrderKeys.fingerprint(req,json);
  var existing=tx.existing(customer.id(),hash,fingerprint);
  if(existing.isPresent())return resume(existing.get());
  CheckoutSnapshot snapshot;
  try{snapshot=validator.prepare(customer,req);}
  catch(OrderException e){var concurrent=tx.existing(customer.id(),hash,fingerprint);if(concurrent.isPresent())return resume(concurrent.get());meters.counter("order.checkout.rejected","status",Integer.toString(e.status())).increment();throw e;}
  long id;
  try{id=tx.accept(customer.id(),hash,fingerprint,snapshot);}
  catch(DataIntegrityViolationException|OrderException e){
   var winner=tx.existing(customer.id(),hash,fingerprint);if(winner.isPresent())return resume(winner.get());
   meters.counter("order.concurrency.conflicts").increment();if(e instanceof OrderException oe)throw oe;
   throw OrderException.conflict("Concurrent checkout or cart version already accepted");
  }
  worker.drive(id);return tx.checkoutReply(id);
 }
 private OperationReply resume(OrderTransactions.Existing e){if(e.processing()){worker.drive(e.id());return tx.checkoutReply(e.id());}return e.reply();}
 public OperationReply cancel(CustomerPrincipal customer,String number){OrderKeys.checkNumber(number);long id=tx.requestCancel(customer.id(),number);worker.drive(id);return tx.cancelReply(id);}
 private CustomerOrder owned(long customer,String number){OrderKeys.checkNumber(number);return orders.findByOrderNumberAndCustomerId(number,customer).orElseThrow(()->OrderException.missing("Order not found"));}
 @Transactional(readOnly=true)
 public OrderDetails details(long customer,String number){return OrderMapper.details(owned(customer,number));}
 @Transactional(readOnly=true)
 public List<HistoryEntry> history(long customer,String number){return owned(customer,number).history.stream().map(OrderMapper::history).toList();}
 @Transactional(readOnly=true)
 public OrderPage list(long customer,int page,int size,OrderStatus status,Instant from,Instant to,String number,String sort){
  if(page<0||page>100000||size<1||size>50||(from!=null&&to!=null&&from.isAfter(to)))throw OrderException.bad("Invalid pagination or date range");
  if(number!=null)OrderKeys.checkNumber(number);
  Sort ordering=switch(sort){case "createdAt,desc"->Sort.by(Sort.Order.desc("createdAt"),Sort.Order.desc("id"));case "createdAt,asc"->Sort.by(Sort.Order.asc("createdAt"),Sort.Order.asc("id"));default->throw OrderException.bad("Unsupported sort");};
  Specification<CustomerOrder> spec=(r,q,cb)->{
   List<jakarta.persistence.criteria.Predicate> p=new ArrayList<>();p.add(cb.equal(r.get("customerId"),customer));
   if(status!=null)p.add(cb.equal(r.get("status"),status));if(from!=null)p.add(cb.greaterThanOrEqualTo(r.<Instant>get("createdAt"),from));
   if(to!=null)p.add(cb.lessThanOrEqualTo(r.<Instant>get("createdAt"),to));if(number!=null)p.add(cb.equal(r.get("orderNumber"),number));
   return cb.and(p.toArray(jakarta.persistence.criteria.Predicate[]::new));};
  var result=orders.findAll(spec,PageRequest.of(page,size,ordering));return new OrderPage(result.getContent().stream().map(OrderMapper::summary).toList(),result.getNumber(),result.getSize(),result.getTotalElements(),result.getTotalPages(),result.isFirst(),result.isLast());
 }
}
