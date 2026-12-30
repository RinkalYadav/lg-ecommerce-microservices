package com.lg.ecommerce.order.integration;
import com.lg.ecommerce.order.OrderServiceApplication;
import com.lg.ecommerce.order.dto.*;
import com.lg.ecommerce.order.enums.*;
import com.lg.ecommerce.order.exception.OrderException;
import io.jsonwebtoken.Jwts;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.http.MediaType;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest(classes={OrderServiceApplication.class,OrderTestSupport.TimeConfig.class})
@ActiveProfiles("test") @AutoConfigureMockMvc
class OrderIntegrationTest extends OrderTestSupport {
 @DynamicPropertySource static void db(DynamicPropertyRegistry r){h2(r,"order_http_test");}
 @Autowired MockMvc mvc;
 private static final String BASE="/api/orders";
 private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder builder){return builder.header("Authorization","Bearer "+customer.bearerToken());}
 private MockHttpServletRequestBuilder checkoutRequest(String key,CheckoutRequest r){return auth(post(BASE+"/checkout")).header("Idempotency-Key",key).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(r));}
 @Test void contextHealthAndSuccessfulCheckout()throws Exception{
  mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
  mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
  mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
  mvc.perform(get(BASE+"/test")).andExpect(status().isUnauthorized());mvc.perform(auth(get(BASE+"/test"))).andExpect(status().isOk());
  var first=mvc.perform(checkoutRequest("first",request())).andExpect(status().isCreated()).andExpect(jsonPath("$.paymentStatus").value("NOT_STARTED")).andExpect(jsonPath("$.status").value("PENDING_PAYMENT")).andReturn().getResponse().getContentAsString();
  var n=JSON.readTree(first).path("orderNumber").asText();assertEquals(2,held());assertEquals(1,RESERVE_MUTATIONS.get());
  assertEquals(first,mvc.perform(checkoutRequest("first",request())).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
  assertEquals(1,orders.count());assertEquals(1,reservations.count());assertEquals(1,operations.count());
  assertEquals("Bearer "+customer.bearerToken(),LAST_USER_BEARER.get());assertEquals("Bearer "+customer.bearerToken(),LAST_CART_BEARER.get());assertEquals("Bearer "+customer.bearerToken(),LAST_BATCH_BEARER.get());
  mvc.perform(auth(get(BASE+"/"+n))).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].unitPrice").value(100)).andExpect(jsonPath("$.totalAmount").value(200));
  mvc.perform(auth(get(BASE+"/"+n+"/history"))).andExpect(status().isOk()).andExpect(jsonPath("$[0].newStatus").value("CREATED")).andExpect(jsonPath("$[2].newStatus").value("PENDING_PAYMENT"));
  mvc.perform(auth(get(BASE+"?status=PENDING_PAYMENT&size=1"))).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
  mvc.perform(auth(get(BASE+"?from=2000-01-01T00:00:00Z&to=2099-01-01T00:00:00Z"))).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
  mvc.perform(auth(get(BASE+"?sort=customerId,asc"))).andExpect(status().isBadRequest());
  mvc.perform(auth(get(BASE+"?page=-1"))).andExpect(status().isBadRequest());mvc.perform(auth(get(BASE+"?status=INVALID"))).andExpect(status().isBadRequest());
  mvc.perform(auth(get(BASE+"?customerId=999"))).andExpect(status().isBadRequest());
  PRICES.put(101L,BigDecimal.valueOf(999));FAIL_INVENTORY.set(true);HIDDEN.add(101L);
  mvc.perform(auth(get(BASE+"/"+n))).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].unitPrice").value(100));
  FAIL_INVENTORY.set(false);
  mvc.perform(auth(post(BASE+"/"+n+"/cancel"))).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));assertEquals(0,held());
  mvc.perform(auth(post(BASE+"/"+n+"/cancel"))).andExpect(status().isOk());assertEquals(1,RELEASE_MUTATIONS.get());assertEquals(0,CONFIRM_MUTATIONS.get());
 }
 @Test void validationAndDuplicateSnapshot()throws Exception{
  PRODUCTS.set(List.of());mvc.perform(checkoutRequest("empty",request())).andExpect(status().isConflict());PRODUCTS.set(List.of(101L));
  var r=request();mvc.perform(checkoutRequest("stale",new CheckoutRequest(2L,r.expectedTotalAmount(),"INR",r.shippingAddress()))).andExpect(status().isConflict());
  mvc.perform(checkoutRequest("amount",new CheckoutRequest(3L,BigDecimal.ONE,"INR",r.shippingAddress()))).andExpect(status().isConflict());
  mvc.perform(checkoutRequest("currency",new CheckoutRequest(3L,r.expectedTotalAmount(),"USD",r.shippingAddress()))).andExpect(status().isBadRequest());
  HIDDEN.add(101L);mvc.perform(checkoutRequest("hidden",r)).andExpect(status().isConflict());HIDDEN.clear();
  PRICES.put(101L,BigDecimal.valueOf(999));mvc.perform(checkoutRequest("price",r)).andExpect(status().isConflict());PRICES.clear();
  CHANGE_VERSION.set(true);mvc.perform(checkoutRequest("changed",r)).andExpect(status().isConflict());CHANGE_VERSION.set(false);
  mvc.perform(auth(post(BASE+"/checkout")).header("Idempotency-Key","bad").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
  var body=JSON.writeValueAsString(request());mvc.perform(auth(post(BASE+"/checkout")).header("Idempotency-Key","bad").contentType(MediaType.APPLICATION_JSON).content(body.substring(0,body.length()-1)+",\"paymentStatus\":\"SUCCESS\"}")).andExpect(status().isBadRequest());
  assertEquals(0,orders.count());assertEquals(0,held());
  assertEquals(201,checkout("first").status());assertEquals(409,callStatus(()->checkout("different")));assertEquals(1,orders.count());
  var different=new CheckoutRequest(CART_VERSION.get(),BigDecimal.ONE,"INR",r.shippingAddress());
  mvc.perform(checkoutRequest("first",different)).andExpect(status().isConflict());
 }
 @Test void authenticationAndOwnership()throws Exception{
  String n=number(checkout("owner"));var other=principal(11,"other@example.test","CUSTOMER");var bearer="Bearer "+other.bearerToken();
  mvc.perform(get(BASE+"/"+n).header("Authorization",bearer).header("X-User-Id","10")).andExpect(status().isNotFound());
  mvc.perform(get(BASE+"/"+n+"/history").header("Authorization",bearer)).andExpect(status().isNotFound());
  mvc.perform(post(BASE+"/"+n+"/cancel").header("Authorization",bearer)).andExpect(status().isNotFound());
  mvc.perform(get(BASE).header("Authorization",bearer)).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
  for(String role:List.of("ADMIN","SELLER"))mvc.perform(get(BASE).header("Authorization","Bearer "+principal(20,role+"@example.test",role).bearerToken())).andExpect(status().isForbidden());
  var auth="Bearer "+customer.bearerToken();ACCOUNTS.put(auth,Map.of("id",10,"email","buyer@example.test","role","SELLER","enabled",true));mvc.perform(auth(get(BASE))).andExpect(status().isForbidden());
  ACCOUNTS.put(auth,Map.of("id",10,"email","buyer@example.test","role","CUSTOMER","enabled",false));mvc.perform(auth(get(BASE))).andExpect(status().isUnauthorized());
  ACCOUNTS.remove(auth);mvc.perform(auth(get(BASE))).andExpect(status().isUnauthorized());
  assertEquals(2,held());assertEquals(0,CONFIRM_MUTATIONS.get());
 }
 @Test void jwtRejectionAndInternalBlock()throws Exception{
  mvc.perform(get(BASE).header("X-User-Id","10")).andExpect(status().isUnauthorized());
  var now=Instant.now();byte[] key=Base64.getDecoder().decode(USER_KEY),wrong=key.clone();wrong[0]^=1;
  String expired=Jwts.builder().issuer(ISSUER).subject("buyer@example.test").claim("role","CUSTOMER").issuedAt(Date.from(now.minusSeconds(60))).expiration(Date.from(now.minusSeconds(10))).signWith(new SecretKeySpec(key,"HmacSHA256"),Jwts.SIG.HS256).compact();
  String issuer=Jwts.builder().issuer("wrong").subject("buyer@example.test").claim("role","CUSTOMER").issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(60))).signWith(new SecretKeySpec(key,"HmacSHA256"),Jwts.SIG.HS256).compact();
  String wrongKey=Jwts.builder().issuer(ISSUER).subject("buyer@example.test").claim("role","CUSTOMER").issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(60))).signWith(new SecretKeySpec(wrong,"HmacSHA256"),Jwts.SIG.HS256).compact();
  String wrongAlg=Jwts.builder().issuer(ISSUER).subject("buyer@example.test").claim("role","CUSTOMER").issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(60))).signWith(new SecretKeySpec(key,"HmacSHA512"),Jwts.SIG.HS512).compact();
  for(String token:List.of("malformed",expired,issuer,wrongKey,wrongAlg,customer.bearerToken()+"x"))mvc.perform(get(BASE).header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
  mvc.perform(auth(post(BASE+"/internal/confirm"))).andExpect(status().isForbidden());assertEquals(0,orders.count());
 }
 @Test void dependencyTimeoutAndInvalidResponse()throws Exception{
  DELAY.set("user");mvc.perform(auth(get(BASE))).andExpect(status().isServiceUnavailable());
  for(String dep:List.of("cart","product","inventory")){DELAY.set(dep);mvc.perform(checkoutRequest("timeout-"+dep,request())).andExpect(status().isServiceUnavailable());}
  DELAY.set("");BAD_PRODUCT.set(true);mvc.perform(checkoutRequest("invalid",request())).andExpect(status().isServiceUnavailable());assertEquals(0,orders.count());
 }
 @Test void batchStockConflictAndSuccessfulMultiItemCheckout(){
  PRODUCTS.set(List.of(101L,102L));OUT_OF_STOCK.set(true);
  assertEquals(409,assertThrows(OrderException.class,()->checkout("uninitialized")).status());assertEquals(0,orders.count());
  OUT_OF_STOCK.set(false);var result=checkout("two-lines");assertEquals(201,result.status());String n=number(result);
  assertEquals(2,RESERVE_MUTATIONS.get());assertEquals(4,held());assertEquals(2,reservations.count());
  var detail=service.details(customer.id(),n);assertEquals(2,detail.items().size());assertEquals(0,new BigDecimal("400.00").compareTo(detail.totalAmount()));
  assertEquals(200,service.cancel(customer,n).status());assertEquals(0,held());assertEquals(2,RELEASE_MUTATIONS.get());
 }
 @Test void partialFailureWithoutDependencyOutage(){
  PRODUCTS.set(List.of(101L,102L));REJECT_PRODUCT.set(102);
  var r=checkout("partial-clean");assertEquals(409,r.status());assertEquals(OrderStatus.FAILED,state(number(r)));assertEquals(0,held());
  assertEquals(1,RESERVE_MUTATIONS.get());assertEquals(1,RELEASE_MUTATIONS.get());assertEquals(409,checkout("partial-clean").status());
 }
 @Test void partialFailureAndReleaseRecovery(){
  PRODUCTS.set(List.of(101L,102L));REJECT_PRODUCT.set(102);FAIL_RELEASE.set(true);
  var result=checkout("partial");assertEquals(202,result.status());String number=number(result);assertEquals(OrderStatus.RECOVERY_REQUIRED,state(number));assertEquals(2,held());assertEquals(1,orders.count());
  assertEquals(202,checkout("partial").status());assertEquals(1,orders.count());FAIL_RELEASE.set(false);advance(6);schedules.runRecovery();
  assertEquals(OrderStatus.FAILED,state(number));assertEquals(0,held());assertEquals(1,RELEASE_MUTATIONS.get());assertEquals(409,checkout("partial").status());
 }
 @Test void lostResponseAndInterruptedIntent(){
  LOSE_RESERVE.set(true);var r=checkout("lost");String number=number(r);assertEquals(202,r.status());assertEquals(1,RESERVE_MUTATIONS.get());
  advance(6);schedules.runRecovery();assertEquals(OrderStatus.PENDING_PAYMENT,state(number));assertEquals(1,RESERVE_MUTATIONS.get());
  CART_VERSION.incrementAndGet();long id=persistOnly("crash-intent");assertEquals(2,orders.count());worker.drive(id);assertEquals(OrderStatus.PENDING_PAYMENT,orders.findById(id).orElseThrow().status);
 }
 @Test void processStopsAfterRemoteSuccessBeforeLocalResult(){
  long id=persistOnly("crash-remote");var claim=tx.claim(id).orElseThrow();var w=tx.next(id,claim);var intent=w.lines().get(0).intent(customer.id());
  inventory.reserve(intent);assertEquals(1,RESERVE_MUTATIONS.get());advance(32);schedules.runRecovery();
  assertEquals(OrderStatus.PENDING_PAYMENT,orders.findById(id).orElseThrow().status);assertEquals(1,RESERVE_MUTATIONS.get());assertEquals(2,held());
 }
 @Test void expiryWhileDependencyUnavailable(){
  String n=number(checkout("expire"));advance(901);FAIL_INVENTORY.set(true);schedules.runExpiry();assertEquals(OrderStatus.RECOVERY_REQUIRED,state(n));
  FAIL_INVENTORY.set(false);advance(6);schedules.runRecovery();assertEquals(OrderStatus.EXPIRED,state(n));assertEquals(0,held());
 }
 @Test void sprint8CaptureAssociationAndLatePayment(){
  String n=number(checkout("capture-association"));var context=tx.paymentContext(n);assertTrue(context.activeHolds());
  String payment="PAY-00000000000000000000000000000001";
  var captured=tx.acceptCapture(n,payment,customer.id(),context.amount(),context.currency());assertEquals("PENDING",captured.result());worker.drive(captured.id());
  assertEquals(OrderStatus.CONFIRMED,state(n));assertEquals("COMPLETED",tx.acceptCapture(n,payment,customer.id(),context.amount(),context.currency()).result());assertEquals(1,CONFIRM_MUTATIONS.get());
  assertEquals("REFUND_REQUIRED",tx.acceptCapture(n,"PAY-00000000000000000000000000000002",customer.id(),context.amount(),context.currency()).result());assertEquals(1,CONFIRM_MUTATIONS.get());
  assertEquals("RECORDED",tx.recordRefund(n,payment,customer.id(),context.amount(),context.currency()));assertEquals(PaymentStatus.REFUNDED,tx.paymentContext(n).paymentStatus());assertEquals(1,CONFIRM_MUTATIONS.get());
 }

 @Test
 void kafkaDevelopmentEndpointDisabledByDefault()
         throws Exception {

  mvc.perform(
          auth(post("/api/orders/dev/kafka/publish"))
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("""
                        {"message":"Must not publish"}
                        """)
  ).andExpect(status().isNotFound());
 }
}
