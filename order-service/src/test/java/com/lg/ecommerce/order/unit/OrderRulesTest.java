package com.lg.ecommerce.order.unit;
import com.lg.ecommerce.order.service.*;
import com.lg.ecommerce.order.enums.*;
import com.lg.ecommerce.order.dto.*;
import com.lg.ecommerce.order.exception.OrderException;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.*;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class OrderRulesTest {
 @Test void uniqueNumbersAndReferences(){
  var n=OrderKeys.number(Instant.parse("2026-12-23T12:00:00Z"));OrderKeys.checkNumber(n);assertTrue(n.startsWith("LG-20261223-"));
  assertEquals(1000,java.util.stream.IntStream.range(0,1000).mapToObj(i->OrderKeys.number(Instant.EPOCH)).collect(java.util.stream.Collectors.toSet()).size());
  String ref=OrderKeys.reference(n,101);assertEquals(OrderKeys.reserveKey(ref),OrderKeys.reserveKey(ref));assertNotEquals(OrderKeys.reserveKey(ref),OrderKeys.releaseKey(ref));
  assertThrows(OrderException.class,()->OrderKeys.keyHash("invalid key"));
 }
 @Test void canonicalFingerprint(){
  var json=JsonMapper.builder().build();var a=new AddressRequest("Name","9999999999"," Address ",null,"City","State","123456","India");
  var r=new CheckoutRequest(0L,new BigDecimal("10.0"),"INR",a);var same=new CheckoutRequest(0L,new BigDecimal("10.00"),"INR",a.normalized());
  assertEquals(OrderKeys.fingerprint(r,json),OrderKeys.fingerprint(same,json));assertNotEquals(OrderKeys.fingerprint(r,json),OrderKeys.fingerprint(new CheckoutRequest(1L,r.expectedTotalAmount(),"INR",a),json));
 }
 @Test void legalStateMachine(){
  OrderStateMachine.require(OrderStatus.CREATED,OrderStatus.RESERVING_STOCK,WorkAction.RESERVE);
  OrderStateMachine.require(OrderStatus.RESERVING_STOCK,OrderStatus.PENDING_PAYMENT,WorkAction.RESERVE);
  OrderStateMachine.require(OrderStatus.RECOVERY_REQUIRED,OrderStatus.CANCELLING,WorkAction.CANCEL);
  assertThrows(OrderException.class,()->OrderStateMachine.require(OrderStatus.FAILED,OrderStatus.CONFIRMED,WorkAction.CONFIRM));
  assertThrows(OrderException.class,()->OrderStateMachine.require(OrderStatus.RECOVERY_REQUIRED,OrderStatus.CONFIRMING,WorkAction.CANCEL));
 }
}
