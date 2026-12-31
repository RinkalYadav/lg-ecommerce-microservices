package com.lg.ecommerce.order.integration;
import com.lg.ecommerce.order.OrderServiceApplication;
import com.lg.ecommerce.order.client.*;
import com.lg.ecommerce.order.dto.*;
import com.lg.ecommerce.order.entity.*;
import com.lg.ecommerce.order.enums.*;
import com.lg.ecommerce.order.orchestration.*;
import com.lg.ecommerce.order.repository.*;
import com.lg.ecommerce.order.scheduler.OrderSchedulers;
import com.lg.ecommerce.order.security.CustomerPrincipal;
import com.lg.ecommerce.order.service.*;
import com.lg.ecommerce.order.exception.OrderException;
import com.sun.net.httpserver.*;
import io.jsonwebtoken.Jwts;
import javax.crypto.spec.SecretKeySpec;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.test.context.*;
import static org.junit.jupiter.api.Assertions.*;
public abstract class OrderTestSupport {
 static final String USER_KEY="AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8gISIjJCUmJygpKissLS4vMDEyMzQ1Njc4OTo7PD0+Pw==";
 static final String INTERNAL_KEY="QEFCQ0RFRkdISUpLTE1OT1BRUlNUVVZXWFlaW1xdXl8=";
 static final String ISSUER="lg-ecommerce-user-service";
 static final ObjectMapper JSON=JsonMapper.builder().build();
 static final AtomicReference<Instant> NOW=new AtomicReference<>(Instant.now());
 static final Map<String,Map<String,Object>> ACCOUNTS=new ConcurrentHashMap<>();
 static final Map<Long,BigDecimal> PRICES=new ConcurrentHashMap<>();
 static final AtomicReference<List<Long>> PRODUCTS=new AtomicReference<>(List.of(101L));
 static final AtomicLong CART_VERSION=new AtomicLong(3);
 static final AtomicReference<String> CURRENCY=new AtomicReference<>("INR");
 static final Set<Long> HIDDEN=ConcurrentHashMap.newKeySet();
 static final AtomicLong REJECT_PRODUCT=new AtomicLong(-1);
 static final AtomicBoolean LOSE_RESERVE=new AtomicBoolean(),FAIL_RELEASE=new AtomicBoolean(),FAIL_INVENTORY=new AtomicBoolean(),BAD_PRODUCT=new AtomicBoolean(),CHANGE_VERSION=new AtomicBoolean(),OUT_OF_STOCK=new AtomicBoolean();
 static final AtomicReference<String> DELAY=new AtomicReference<>("");
 static final AtomicInteger RESERVE_MUTATIONS=new AtomicInteger(),RELEASE_MUTATIONS=new AtomicInteger(),CONFIRM_MUTATIONS=new AtomicInteger(),UNEXPECTED=new AtomicInteger();
 static final AtomicInteger CART_CALLS=new AtomicInteger(),PRODUCT_CALLS=new AtomicInteger(),BATCH_CALLS=new AtomicInteger();
 static final Map<String,MockHold> BY_KEY=new HashMap<>();static final Set<String> SEALED=new HashSet<>();
 static final AtomicReference<String> LAST_USER_BEARER=new AtomicReference<>(),LAST_CART_BEARER=new AtomicReference<>(),LAST_BATCH_BEARER=new AtomicReference<>();
 static final HttpServer SERVER=server();
 @Autowired protected OrderRepository orders;@Autowired protected ReservationRepository reservations;@Autowired protected OperationRepository operations;
 @Autowired protected OrderTransactions tx;@Autowired protected OrderWorker worker;@Autowired protected OrderService service;@Autowired protected CheckoutValidator validator;@Autowired protected InventoryClient inventory;@Autowired protected OrderSchedulers schedules;
 protected CustomerPrincipal customer;
 @TestConfiguration public static class TimeConfig{
  @Bean @Primary Clock testClock(){return new Clock(){public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}public Instant instant(){return NOW.get();}};}
 }
 static record MockHold(UUID id,InventoryClient.Intent intent,LocalDateTime expiry,AtomicReference<String> status){
  Map<String,Object> body(String state){return Map.of("reservationId",id.toString(),"productId",intent.productId(),"referenceId",intent.referenceId(),"quantity",intent.quantity(),"status",state,"expiresAt",expiry.toString());}
 }
 static HttpServer server(){
  try{
   var s=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
   s.setExecutor(Executors.newFixedThreadPool(32,r->{Thread t=new Thread(r);t.setDaemon(true);return t;}));
   s.createContext("/",e->{try{handle(e);}catch(Exception ex){try{send(e,500,Map.of("message","mock error"));}catch(Exception ignored){}}});s.start();return s;
  }catch(java.io.IOException e){throw new IllegalStateException(e);}
 }
 static void handle(HttpExchange e)throws Exception{
  String path=e.getRequestURI().getPath(),method=e.getRequestMethod(),bearer=e.getRequestHeaders().getFirst("Authorization");
  Map<String,Object> account=bearer==null?null:ACCOUNTS.get(bearer);
  if(path.equals("/api/users/me")){delay("user");LAST_USER_BEARER.set(bearer);send(e,account==null?401:200,account==null?Map.of():account);return;}
  if(path.equals("/api/cart")&&method.equals("GET")){
   delay("cart");CART_CALLS.incrementAndGet();LAST_CART_BEARER.set(bearer);if(account==null){send(e,401,Map.of());return;}
   var list=PRODUCTS.get().stream().map(id->Map.of("productId",id,"quantity",2,"currentUnitPrice",new BigDecimal("100.00"),"currency",CURRENCY.get(),"available",true)).toList();
   send(e,200,Map.of("cartId",((Number)account.get("id")).longValue()+1000,"cartVersion",CART_VERSION.get(),"items",list,"distinctItemCount",list.size(),"totalQuantity",list.size()*2,"totalAmount",BigDecimal.valueOf(list.size()*200L),"currency",CURRENCY.get(),"pricingComplete",true,"availabilityComplete",true,"allItemsAvailable",true));return;
  }
  if(path.equals("/api/cart/validate")&&method.equals("POST")){
   if(account==null){send(e,401,Map.of());return;}LAST_CART_BEARER.set(bearer);
   if(CHANGE_VERSION.get())CART_VERSION.incrementAndGet();
   send(e,200,Map.of("valid",true,"cartVersion",CART_VERSION.get(),"pricingComplete",true,"availabilityComplete",true,"allItemsAvailable",true,
     "items",PRODUCTS.get().stream().map(id->Map.of("productId",id,"requestedQuantity",2,"available",true,"status","AVAILABLE")).toList()));return;
  }
  if(path.matches("/api/products/[0-9]+")){
   if (!"no-cache".equals(e.getRequestHeaders().getFirst("Cache-Control"))) {send(e,400,Map.of());return;}
   delay("product");PRODUCT_CALLS.incrementAndGet();long id=Long.parseLong(path.substring(path.lastIndexOf('/')+1));
   if(HIDDEN.contains(id)){send(e,404,Map.of());return;}if(BAD_PRODUCT.get()){send(e,200,Map.of("id",id));return;}
   send(e,200,Map.of("id",id,"name","LG "+id,"sku","SKU-"+id,"sellerId",16,"price",PRICES.getOrDefault(id,new BigDecimal("100.00")),"currency",CURRENCY.get(),"status","ACTIVE","category",Map.of("id",1,"name","Test")));return;
  }
  if(path.equals("/api/inventory/availability/batch")){
   delay("inventory");BATCH_CALLS.incrementAndGet();LAST_BATCH_BEARER.set(bearer);
   if(account==null||FAIL_INVENTORY.get()){send(e,503,Map.of());return;}
   var requested=JSON.readValue(e.getRequestBody().readAllBytes(),InventoryClient.BatchRequest.class);
   send(e,200,Map.of("allAvailable",!OUT_OF_STOCK.get(),"items",requested.items().stream().map(i->Map.of("productId",i.productId(),"requestedQuantity",i.quantity(),"available",!OUT_OF_STOCK.get(),"availabilityStatus",OUT_OF_STOCK.get()?"NOT_INITIALIZED":"IN_STOCK")).toList()));return;
  }
  if(path.startsWith("/api/inventory/internal/reservations")){
   if(FAIL_INVENTORY.get()){send(e,503,Map.of());return;}
   var claims=Jwts.parser().verifyWith(new SecretKeySpec(Base64.getDecoder().decode(INTERNAL_KEY),"HmacSHA256")).requireIssuer("lg-ecommerce-internal").requireAudience("inventory-service").requireSubject("order-service").clock(()->Date.from(NOW.get())).build().parseSignedClaims(bearer.substring(7)).getPayload();
   String scope=claims.get("scope",String.class);
   String key=e.getRequestHeaders().getFirst("Idempotency-Key");
   synchronized(BY_KEY){
    if(path.equals("/api/inventory/internal/reservations")||path.endsWith("/abort")){
     var intent=JSON.readValue(e.getRequestBody().readAllBytes(),InventoryClient.Intent.class);
     if(!OrderKeys.reserveKey(intent.referenceId()).equals(key)||!scope.equals(path.endsWith("/abort")?"inventory:release":"inventory:reserve")){UNEXPECTED.incrementAndGet();send(e,403,Map.of());return;}
     MockHold prior=BY_KEY.get(key);
     if(prior!=null){send(e,201,prior.body("RESERVED"));return;}
     if(path.endsWith("/abort")||SEALED.contains(key)){
      SEALED.add(key);send(e,409,Map.of("reservationAborted",true,"referenceId",intent.referenceId(),"productId",intent.productId(),"quantity",intent.quantity(),"requesterId",intent.requesterId()));return;
     }
     if(REJECT_PRODUCT.get()==intent.productId()){send(e,409,Map.of("message","Insufficient stock"));return;}
     var h=new MockHold(UUID.randomUUID(),intent,LocalDateTime.ofInstant(NOW.get().plusSeconds(900),ZoneOffset.UTC),new AtomicReference<>("RESERVED"));
     BY_KEY.put(key,h);RESERVE_MUTATIONS.incrementAndGet();if(LOSE_RESERVE.getAndSet(false)){e.close();return;}send(e,201,h.body("RESERVED"));return;
    }
    String[] parts=path.split("/");UUID id=UUID.fromString(parts[5]);
    var hold=BY_KEY.values().stream().filter(h->h.id().equals(id)).findFirst().orElse(null);
    if(hold==null){send(e,404,Map.of());return;}
    if(hold.status().get().equals("RESERVED")&&!hold.expiry().toInstant(ZoneOffset.UTC).isAfter(NOW.get()))hold.status().set("EXPIRED");
    if(method.equals("GET")&&scope.equals("inventory:read")){send(e,200,hold.body(hold.status().get()));return;}
    if(path.endsWith("/release")&&scope.equals("inventory:release")&&OrderKeys.releaseKey(hold.intent().referenceId()).equals(key)){
     if(FAIL_RELEASE.get()){send(e,503,Map.of());return;}
     if(hold.status().compareAndSet("RESERVED","RELEASED"))RELEASE_MUTATIONS.incrementAndGet();
     send(e,hold.status().get().equals("RELEASED")?200:409,hold.body(hold.status().get()));return;
    }
    if(path.endsWith("/confirm")&&scope.equals("inventory:confirm")&&OrderKeys.confirmKey(hold.intent().referenceId()).equals(key)){
     if(hold.status().compareAndSet("RESERVED","CONFIRMED"))CONFIRM_MUTATIONS.incrementAndGet();
     send(e,hold.status().get().equals("CONFIRMED")?200:409,hold.body(hold.status().get()));return;
    }
   }
  }
  UNEXPECTED.incrementAndGet();send(e,403,Map.of());
 }
 static void delay(String service)throws InterruptedException{if(DELAY.get().equals(service))Thread.sleep(1300);}
 static void send(HttpExchange e,int status,Object body)throws java.io.IOException{
  byte[] b=JSON.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);e.getResponseHeaders().set("Content-Type","application/json");
  e.sendResponseHeaders(status,b.length);try(var stream=e.getResponseBody()){stream.write(b);}
 }
 @DynamicPropertySource static void common(DynamicPropertyRegistry r){
  r.add("jwt.secret",()->USER_KEY);r.add("order.inventory.secret",()->INTERNAL_KEY);
  for(String service:List.of("user-service","cart-service","product-service","inventory-service"))
   r.add("spring.cloud.discovery.client.simple.instances."+service+"[0].uri",()->"http://127.0.0.1:"+SERVER.getAddress().getPort());
 }
 protected static void h2(DynamicPropertyRegistry r,String name){
  r.add("spring.datasource.url",()->"jdbc:h2:mem:"+name+";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=5000");
  r.add("spring.datasource.username",()->"sa");r.add("spring.datasource.password",()->"");r.add("spring.datasource.driver-class-name",()->"org.h2.Driver");
  r.add("spring.datasource.hikari.connection-init-sql",()->"SELECT 1");r.add("spring.jpa.database-platform",()->"org.hibernate.dialect.H2Dialect");r.add("spring.jpa.hibernate.ddl-auto",()->"create-drop");
 }
 @BeforeEach protected void reset(){
  operations.deleteAll();orders.deleteAll();assertEquals(0,reservations.count());
  NOW.set(Instant.now());ACCOUNTS.clear();PRICES.clear();PRODUCTS.set(List.of(101L));CART_VERSION.set(3);CURRENCY.set("INR");HIDDEN.clear();REJECT_PRODUCT.set(-1);
  LOSE_RESERVE.set(false);FAIL_RELEASE.set(false);FAIL_INVENTORY.set(false);BAD_PRODUCT.set(false);CHANGE_VERSION.set(false);OUT_OF_STOCK.set(false);DELAY.set("");
  synchronized(BY_KEY){BY_KEY.clear();SEALED.clear();}
  RESERVE_MUTATIONS.set(0);RELEASE_MUTATIONS.set(0);CONFIRM_MUTATIONS.set(0);UNEXPECTED.set(0);CART_CALLS.set(0);PRODUCT_CALLS.set(0);BATCH_CALLS.set(0);
  customer=principal(10,"buyer@example.test","CUSTOMER");
 }
 @AfterEach void noUnexpected(){assertEquals(0,UNEXPECTED.get());}
 protected CustomerPrincipal principal(long id,String email,String role){
  String token=Jwts.builder().issuer(ISSUER).subject(email).claim("role",role).issuedAt(Date.from(Instant.now().minusSeconds(1))).expiration(Date.from(Instant.now().plusSeconds(600))).signWith(new SecretKeySpec(Base64.getDecoder().decode(USER_KEY),"HmacSHA256"),Jwts.SIG.HS256).compact();
  ACCOUNTS.put("Bearer "+token,Map.of("id",id,"email",email,"role",role,"enabled",true));return new CustomerPrincipal(id,token);
 }
 protected CheckoutRequest request(){return new CheckoutRequest(CART_VERSION.get(),BigDecimal.valueOf(PRODUCTS.get().size()*200L).setScale(2),"INR",new AddressRequest("Test Buyer","9999999999","Local Test Address",null,"City","State","123456","India"));}
 protected OperationReply checkout(String key){return service.checkout(customer,request(),key);}
 protected String number(OperationReply r){return JSON.readTree(r.json()).path("orderNumber").asText();}
 protected long localId(String n){return orders.findByOrderNumber(n).orElseThrow().id;}
 protected OrderStatus state(String n){return service.details(customer.id(),n).status();}
 protected void advance(long seconds){NOW.updateAndGet(n->n.plusSeconds(seconds));}
 protected int held(){synchronized(BY_KEY){return BY_KEY.values().stream().filter(h->h.status().get().equals("RESERVED")).mapToInt(h->h.intent().quantity()).sum();}}
 protected int callStatus(Callable<OperationReply> c)throws Exception{try{return c.call().status();}catch(OrderException e){return e.status();}catch(org.springframework.dao.PessimisticLockingFailureException|org.springframework.dao.OptimisticLockingFailureException e){return 409;}}
 protected long persistOnly(String key){var r=request();return tx.accept(customer.id(),OrderKeys.keyHash(key),OrderKeys.fingerprint(r,JSON),validator.prepare(customer,r));}
}
