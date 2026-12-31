package com.lg.ecommerce.cart.integration;

import com.lg.ecommerce.cart.entity.*;
import com.lg.ecommerce.cart.repository.*;
import com.lg.ecommerce.cart.service.*;
import com.lg.ecommerce.cart.service.impl.*;
import com.lg.ecommerce.cart.security.CustomerPrincipal;
import com.lg.ecommerce.cart.dto.request.*;
import com.lg.ecommerce.cart.client.*;
import com.lg.ecommerce.cart.exception.CartException;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;
import io.jsonwebtoken.Jwts;
import javax.crypto.spec.SecretKeySpec;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.DynamicPropertyRegistry;
import static org.junit.jupiter.api.Assertions.*;

abstract class CartTestSupport {
    static final String KEY="AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8gISIjJCUmJygpKissLS4vMDEyMzQ1Njc4OTo7PD0+Pw==";
    static final String ISSUER="lg-ecommerce-user-service";
    static final ObjectMapper JSON=JsonMapper.builder().build();
    static final Map<String,String> ACCOUNTS=new ConcurrentHashMap<>();
    static final Map<Long,BigDecimal> PRICES=new ConcurrentHashMap<>();
    static final Set<Long> HIDDEN=ConcurrentHashMap.newKeySet();
    static final Set<Long> UNINITIALIZED=ConcurrentHashMap.newKeySet();
    static final Map<Long,Integer> STOCK=new ConcurrentHashMap<>();
    static final AtomicReference<String> CURRENCY=new AtomicReference<>("INR"),USER_BEARER=new AtomicReference<>(),BATCH_BEARER=new AtomicReference<>();
    static final AtomicInteger USER_STATUS=new AtomicInteger(200),PRODUCT_STATUS=new AtomicInteger(200),INVENTORY_STATUS=new AtomicInteger(200),LAST_QUANTITY=new AtomicInteger(),BATCH_CALLS=new AtomicInteger(),FORBIDDEN_CALLS=new AtomicInteger();
    static final AtomicBoolean INVALID_PRODUCT=new AtomicBoolean(),INVALID_INVENTORY=new AtomicBoolean();
    static final AtomicReference<String> DELAY_SERVICE=new AtomicReference<>("");
    static final HttpServer SERVER=server();
    @Autowired CartRepository carts;
    @Autowired CartItemRepository items;
    @Autowired CartOperationRepository operations;
    @Autowired CartReader reader;
    @Autowired CartTransactions tx;
    @Autowired CartService service;
    CustomerPrincipal customer;
    static HttpServer server(){
        try{
            var s=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
            s.setExecutor(Executors.newFixedThreadPool(32,r->{Thread t=new Thread(r);t.setDaemon(true);return t;}));
            s.createContext("/",e->{
                try{
                    String path=e.getRequestURI().getPath();
                    String method=e.getRequestMethod(),auth=e.getRequestHeaders().getFirst("Authorization");
                    if(path.equals("/api/users/me")&&method.equals("GET")){
                        delay("user");USER_BEARER.set(auth);int status=USER_STATUS.get();String a=auth==null?null:ACCOUNTS.get(auth);
                        if(status==200&&a==null)status=401;
                        send(e,status,status==200?a:"{}");return;
                    }
                    if(path.matches("/api/products/[0-9]+")&&method.equals("GET")){
                        if (!"no-cache".equals(e.getRequestHeaders().getFirst("Cache-Control"))) {send(e,400,"{}");return;}
                        delay("product");long id=Long.parseLong(path.substring(path.lastIndexOf('/')+1));
                        int status=PRODUCT_STATUS.get();if(HIDDEN.contains(id)||id==999)status=404;
                        if(status!=200){send(e,status,"{}");return;}
                        if(INVALID_PRODUCT.get()){send(e,200,JSON.writeValueAsString(Map.of("id",id)));return;}
                        var price=PRICES.getOrDefault(id,new BigDecimal("100.00"));
                        send(e,200,JSON.writeValueAsString(Map.of("id",id,"name","LG "+id+" "+"X".repeat(145),"sku","SKU-"+id,"sellerId",10,"price",price,"currency",CURRENCY.get(),"status","ACTIVE","category",Map.of("id",1,"name","Electronics"),"description","extra field")));
                        return;
                    }
                    if(path.matches("/api/inventory/[0-9]+/availability")&&method.equals("GET")){
                        delay("inventory");int status=INVENTORY_STATUS.get();long id=Long.parseLong(path.split("/")[3]);
                        int quantity=Integer.parseInt(e.getRequestURI().getQuery().split("=")[1]);LAST_QUANTITY.set(quantity);
                        if(HIDDEN.contains(id))status=404;
                        if(status==200)send(e,200,INVALID_INVENTORY.get()?"{}":JSON.writeValueAsString(availability(id,quantity)));
                        else send(e,status,"{}");return;
                    }
                    if(path.equals("/api/inventory/availability/batch")&&method.equals("POST")){
                        delay("inventory");BATCH_CALLS.incrementAndGet();BATCH_BEARER.set(auth);
                        int status=INVENTORY_STATUS.get();if(auth==null||!ACCOUNTS.containsKey(auth))status=401;
                        if(status!=200){send(e,status,"{}");return;}
                        var batch=JSON.readValue(e.getRequestBody().readAllBytes(),InventoryClient.BatchRequest.class);
                        if(batch.items().stream().anyMatch(i->HIDDEN.contains(i.productId()))){send(e,404,"{}");return;}
                        var result=batch.items().stream().map(i->availability(i.productId(),i.quantity())).toList();
                        send(e,200,INVALID_INVENTORY.get()?"{}":JSON.writeValueAsString(Map.of("allAvailable",result.stream().allMatch(InventoryClient.Availability::available),"items",result)));
                        return;
                    }
                    FORBIDDEN_CALLS.incrementAndGet();send(e,403,"{}");
                }catch(Exception ex){try{send(e,500,"{}");}catch(Exception ignored){}}
            });s.start();return s;
        }catch(Exception ex){throw new IllegalStateException(ex);}
    }
    static void delay(String name)throws InterruptedException{if(name.equals(DELAY_SERVICE.get()))Thread.sleep(1400);}
    static InventoryClient.Availability availability(long id,int quantity){
        boolean available=!UNINITIALIZED.contains(id)&&STOCK.getOrDefault(id,100)>=quantity;
        return new InventoryClient.Availability(id,quantity,available,UNINITIALIZED.contains(id)?"NOT_INITIALIZED":available?"IN_STOCK":"OUT_OF_STOCK");
    }
    static void send(HttpExchange e,int status,String body)throws java.io.IOException{
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(status,bytes.length);
        try(var out=e.getResponseBody()){out.write(bytes);}
    }
    @DynamicPropertySource static void common(DynamicPropertyRegistry r){
        r.add("jwt.secret",()->KEY);r.add("jwt.issuer",()->ISSUER);
        r.add("spring.cloud.discovery.client.simple.instances.user-service[0].uri",()->"http://127.0.0.1:"+SERVER.getAddress().getPort());
        r.add("spring.cloud.discovery.client.simple.instances.product-service[0].uri",()->"http://127.0.0.1:"+SERVER.getAddress().getPort());
        r.add("spring.cloud.discovery.client.simple.instances.inventory-service[0].uri",()->"http://127.0.0.1:"+SERVER.getAddress().getPort());
        r.add("cart.max-items",()->3);r.add("cart.max-quantity-per-item",()->12);r.add("cart.max-total-quantity",()->12);
        r.add("cart.max-add-attempts",()->4);r.add("cart.currency",()->"INR");
    }
    static void isolatedH2(DynamicPropertyRegistry r,String name){
        r.add("spring.datasource.url",()->"jdbc:h2:mem:"+name+";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=5000");
        r.add("spring.datasource.username",()->"sa");r.add("spring.datasource.password",()->"");
        r.add("spring.datasource.driver-class-name",()->"org.h2.Driver");r.add("spring.datasource.hikari.connection-init-sql",()->"SELECT 1");
        r.add("spring.jpa.database-platform",()->"org.hibernate.dialect.H2Dialect");r.add("spring.jpa.hibernate.ddl-auto",()->"create-drop");
    }
    @BeforeEach void reset(){
        operations.deleteAll();carts.deleteAll();assertEquals(0,items.count());
        ACCOUNTS.clear();PRICES.clear();HIDDEN.clear();UNINITIALIZED.clear();STOCK.clear();CURRENCY.set("INR");USER_BEARER.set(null);BATCH_BEARER.set(null);
        USER_STATUS.set(200);PRODUCT_STATUS.set(200);INVENTORY_STATUS.set(200);LAST_QUANTITY.set(0);BATCH_CALLS.set(0);FORBIDDEN_CALLS.set(0);
        INVALID_PRODUCT.set(false);INVALID_INVENTORY.set(false);DELAY_SERVICE.set("");
        customer=principal(10L,"buyer@example.test","CUSTOMER");
    }
    @AfterEach void noStockMutations(){assertEquals(0,FORBIDDEN_CALLS.get(),"Cart called an unexpected downstream endpoint");}
    static String profile(long id,String email,String role,boolean enabled){return JSON.writeValueAsString(Map.of("id",id,"email",email,"role",role,"enabled",enabled));}
    static io.jsonwebtoken.JwtBuilder claims(String email,String role){
        return Jwts.builder().issuer(ISSUER).subject(email).claim("role",role).issuedAt(Date.from(Instant.now().minusSeconds(1))).expiration(Date.from(Instant.now().plusSeconds(600)));
    }
    static String userToken(String email,String role){
        return claims(email,role).signWith(new SecretKeySpec(Base64.getDecoder().decode(KEY),"HmacSHA256"),Jwts.SIG.HS256).compact();
    }
    static CustomerPrincipal principal(long id,String email,String role){
        String token=userToken(email,role);ACCOUNTS.put("Bearer "+token,profile(id,email,role,true));return new CustomerPrincipal(id,token);
    }
    OperationReply add(long id,int qty,String key){return service.add(customer,new AddItemRequest(id,qty),key);}
    CartSnapshot.Item item(long id){return reader.snapshot(customer.id()).byProduct(id).orElseThrow();}
    int quantity(long id){return reader.snapshot(customer.id()).byProduct(id).map(CartSnapshot.Item::quantity).orElse(0);}
    int callStatus(Callable<OperationReply> work)throws Exception{
        try{return work.call().status();}catch(CartException ex){return ex.status();}catch(org.springframework.dao.PessimisticLockingFailureException|org.springframework.dao.OptimisticLockingFailureException ex){return 409;}
    }
}
