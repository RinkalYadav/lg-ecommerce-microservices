package com.lg.ecommerce.inventory.integration;

import com.lg.ecommerce.inventory.security.ServiceTokens;
import com.lg.ecommerce.inventory.security.CurrentAccount;
import com.lg.ecommerce.inventory.security.ServicePrincipal;
import com.lg.ecommerce.inventory.repository.*;
import com.lg.ecommerce.inventory.service.InventoryService;
import com.lg.ecommerce.inventory.service.impl.InventoryTransactions;
import com.lg.ecommerce.inventory.dto.request.*;
import com.lg.ecommerce.inventory.enums.*;
import com.lg.ecommerce.inventory.service.OperationReply;
import com.lg.ecommerce.inventory.exception.InventoryException;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.DynamicPropertyRegistry;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;

abstract class InventoryTestSupport {
    static final String USER_KEY="AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8gISIjJCUmJygpKissLS4vMDEyMzQ1Njc4OTo7PD0+Pw==";
    static final String INTERNAL_KEY="QEFCQ0RFRkdISUpLTE1OT1BRUlNUVVZXWFlaW1xdXl8=";
    static final String PRODUCT_KEY="YGFiY2RlZmdoaWprbG1ub3BxcnN0dXZ3eHl6e3x9fn8=";
    static final Clock SYSTEM=Clock.systemUTC();
    static final AtomicInteger USER_STATUS=new AtomicInteger(200),PRODUCT_STATUS=new AtomicInteger(200);
    static final Map<String,String> ACCOUNTS=new ConcurrentHashMap<>();
    static final AtomicReference<String> CATALOG_STATUS=new AtomicReference<>("ACTIVE");
    static final AtomicBoolean CATEGORY_ACTIVE=new AtomicBoolean(true);
    static final HttpServer SERVER=server();
    @Autowired InventoryRepository inventories;
    @Autowired StockReservationRepository reservations;
    @Autowired StockMovementRepository movements;
    @Autowired InventoryOperationRepository operations;
    @Autowired InventoryService inventory;
    @Autowired InventoryTransactions tx;
    @Autowired MutableClock clock;
    static final CurrentAccount SELLER=new CurrentAccount(10L,"seller@example.test","SELLER",true);
    static final ServicePrincipal ORDER=new ServicePrincipal("dev-order-service",Set.of("inventory:reserve","inventory:read","inventory:confirm","inventory:release"));
    @TestConfiguration static class TimeConfig {
        @Bean @Primary MutableClock mutableClock(){return new MutableClock();}
    }
    static class MutableClock extends Clock {
        private final AtomicReference<Instant> instant=new AtomicReference<>(Instant.now());
        public ZoneId getZone(){return ZoneOffset.UTC;}
        public Clock withZone(ZoneId zone){return Clock.fixed(instant(),zone);}
        public Instant instant(){return instant.get();}
        void advance(Duration duration){instant.updateAndGet(i->i.plus(duration));}
        void reset(){instant.set(Instant.now());}
    }
    static HttpServer server(){
        try{
            var s=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
            s.createContext("/api/users/me",e->{
                String header=e.getRequestHeaders().getFirst("Authorization");String account=header==null?null:ACCOUNTS.get(header);
                int status=USER_STATUS.get();if(status==200&&account==null)status=401;
                send(e,status,status==200?account:"{}");
            });
            s.createContext("/api/products/internal/",e->{
                int status=PRODUCT_STATUS.get();
                try{
                    String h=e.getRequestHeaders().getFirst("Authorization");
                    var c=Jwts.parser().verifyWith(ServiceTokens.key(PRODUCT_KEY)).requireIssuer("lg-ecommerce-internal").requireAudience("product-service").build().parseSignedClaims(h.substring(7)).getPayload();
                    if(!"inventory-service".equals(c.getSubject())||!"product:inventory-metadata".equals(c.get("scope",String.class)))status=403;
                }catch(Exception ex){status=401;}
                var split=e.getRequestURI().getPath().split("/");
                long id=Long.parseLong(split[4]);if(id==999)status=404;
                send(e,status,status==200?String.format("""
                   {"productId":%d,"sellerId":10,"status":"%s","categoryActive":%s}
                   """,id,CATALOG_STATUS.get(),CATEGORY_ACTIVE.get()):"{}");
            });s.start();return s;
        }catch(Exception e){throw new IllegalStateException(e);}
    }
    static void send(com.sun.net.httpserver.HttpExchange e,int status,String body)throws java.io.IOException{
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
        e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(status,bytes.length);
        try(var out=e.getResponseBody()){out.write(bytes);}
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r){
        r.add("jwt.secret",()->USER_KEY);r.add("jwt.issuer",()->"lg-ecommerce-user-service");
        r.add("inventory.service-token.secret",()->INTERNAL_KEY);r.add("inventory.product-token.secret",()->PRODUCT_KEY);
        r.add("inventory.service-token.issuer",()->"lg-ecommerce-internal");r.add("inventory.product-token.issuer",()->"lg-ecommerce-internal");
        r.add("spring.cloud.discovery.client.simple.instances.user-service[0].uri",()->"http://127.0.0.1:"+SERVER.getAddress().getPort());
        r.add("spring.cloud.discovery.client.simple.instances.product-service[0].uri",()->"http://127.0.0.1:"+SERVER.getAddress().getPort());
    }
    @BeforeEach void reset(){
        movements.deleteAll();reservations.deleteAll();operations.deleteAll();inventories.deleteAll();
        clock.reset();ACCOUNTS.clear();USER_STATUS.set(200);PRODUCT_STATUS.set(200);CATALOG_STATUS.set("ACTIVE");CATEGORY_ACTIVE.set(true);
    }
    static String user(long id,String email,String role){
        String token="Bearer "+Jwts.builder().issuer("lg-ecommerce-user-service").subject(email).claim("role",role)
            .issuedAt(Date.from(Instant.now().minusSeconds(2))).expiration(Date.from(Instant.now().plusSeconds(300)))
            .signWith(ServiceTokens.key(USER_KEY),Jwts.SIG.HS256).compact();
        ACCOUNTS.put(token,profile(id,email,role,true));return token;
    }
    static String profile(long id,String email,String role,boolean enabled){return String.format("""
      {"id":%d,"email":"%s","role":"%s","enabled":%s}
      """,id,email,role,enabled);}
    String serviceToken(String scopes){
        return "Bearer "+Jwts.builder().issuer("lg-ecommerce-internal").subject("dev-order-service").audience().add("inventory-service").and()
            .issuedAt(Date.from(clock.instant().minusSeconds(1))).expiration(Date.from(clock.instant().plusSeconds(120))).claim("scope",scopes)
            .signWith(ServiceTokens.key(INTERNAL_KEY),Jwts.SIG.HS256).compact();
    }
    void init(int qty){assertEquals(201,inventory.initialize(new InitializeRequest(101L,qty),"init",SELLER).status());}
    UUID reserve(int qty,String ref,String key){
        var result=inventory.reserve(new ReserveRequest(101L,qty,ref,25L),key,ORDER);
        assertEquals(201,result.status());return UUID.fromString(com.jayway.jsonpath.JsonPath.read(result.json(),"$.reservationId"));
    }
    void stock(int total,int reserved){var i=inventories.findByProductId(101L).orElseThrow();assertEquals(total,i.getTotalQuantity());assertEquals(reserved,i.getReservedQuantity());assertEquals(total-reserved,i.getAvailableQuantity());}
    long movement(StockMovementType type){return movements.countByMovementType(type);}
    static int callStatus(Callable<OperationReply> c)throws Exception{try{return c.call().status();}catch(InventoryException ex){return ex.status();}catch(org.springframework.dao.PessimisticLockingFailureException ex){return 409;}}
}
