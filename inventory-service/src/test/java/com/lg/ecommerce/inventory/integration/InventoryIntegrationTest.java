package com.lg.ecommerce.inventory.integration;

import com.lg.ecommerce.inventory.dto.request.*;
import com.lg.ecommerce.inventory.enums.*;
import com.lg.ecommerce.inventory.exception.InventoryException;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes={com.lg.ecommerce.inventory.InventoryServiceApplication.class,InventoryTestSupport.TimeConfig.class})
@ActiveProfiles("test")
@AutoConfigureMockMvc

class InventoryIntegrationTest extends InventoryTestSupport {
    @org.springframework.test.context.DynamicPropertySource
    static void isolatedH2(org.springframework.test.context.DynamicPropertyRegistry r){
        r.add("spring.datasource.url",()->"jdbc:h2:mem:lg_inventory_http_test;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=5000");
        r.add("spring.datasource.driver-class-name",()->"org.h2.Driver");
        r.add("spring.datasource.username",()->"sa"); r.add("spring.datasource.password",()->"");
        r.add("spring.datasource.hikari.connection-init-sql",()->"SELECT 1");
        r.add("spring.jpa.database-platform",()->"org.hibernate.dialect.H2Dialect");
        r.add("spring.jpa.hibernate.ddl-auto",()->"create-drop");
    }

    @Autowired MockMvc mvc;
    private static final String BASE="/api/inventory";
    @Test void healthAndSwagger()throws Exception{
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        mvc.perform(get(BASE+"/test")).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE+"/test").header("Authorization",user(10,"seller@example.test","SELLER"))).andExpect(status().isOk());
    }
    @Test void initializationOwnershipAndRoleChanges()throws Exception{
        String seller=user(10,"seller@example.test","SELLER"),other=user(11,"other@example.test","SELLER"),admin=user(1,"admin@example.test","ADMIN");
        var body="""
            {"productId":101,"initialQuantity":100}
            """;
        mvc.perform(post(BASE).header("Authorization",other).header("Idempotency-Key","init").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(post(BASE).header("Authorization",seller).header("Idempotency-Key","init").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andExpect(jsonPath("$.sellerId").value(10));
        mvc.perform(get(BASE+"/101").header("Authorization",other).header("X-User-Id","10").header("X-User-Role","ADMIN")).andExpect(status().isForbidden());
        mvc.perform(get(BASE+"/101").header("Authorization",admin)).andExpect(status().isOk());
        ACCOUNTS.put(seller,profile(10,"seller@example.test","CUSTOMER",true));
        mvc.perform(get(BASE+"/101").header("Authorization",seller)).andExpect(status().isForbidden());
        ACCOUNTS.put(seller,profile(10,"seller@example.test","SELLER",false));
        mvc.perform(get(BASE+"/101").header("Authorization",seller)).andExpect(status().isUnauthorized());
        ACCOUNTS.remove(seller);
        mvc.perform(get(BASE+"/101").header("Authorization",seller)).andExpect(status().isUnauthorized());
        assertEquals(1,movement(StockMovementType.INITIAL_STOCK));
    }
    @Test void stockAndIdempotency()throws Exception{
        init(100);reserve(30,"order-1","reserve");
        var add=new AdjustmentRequest(50,"shipment");
        var first=inventory.adjust(101,add,true,"add",SELLER);
        assertEquals(first,inventory.adjust(101,add,true,"add",SELLER));
        assertEquals(409,assertThrows(InventoryException.class,()->inventory.adjust(101,new AdjustmentRequest(2,"shipment"),true,"add",SELLER)).status());
        assertEquals(409,assertThrows(InventoryException.class,()->inventory.adjust(101,new AdjustmentRequest(121,"damaged"),false,"remove",SELLER)).status());
        stock(150,30);
        inventory.adjust(101,new AdjustmentRequest(20,"damaged"),false,"remove",SELLER);
        stock(130,30);assertEquals(1,movement(StockMovementType.STOCK_ADDED));assertEquals(1,movement(StockMovementType.STOCK_REMOVED));
        String seller=user(10,"seller@example.test","SELLER");
        mvc.perform(get(BASE+"/101/movements").header("Authorization",seller)).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(4));
        mvc.perform(get(BASE+"/my-inventory").header("Authorization",seller)).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get(BASE+"/admin?lowStockThreshold=100").header("Authorization",user(1,"admin@example.test","ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
    }
    @Test void availabilityAndBatch()throws Exception{
        mvc.perform(get(BASE+"/101/availability")).andExpect(status().isOk()).andExpect(jsonPath("$.availabilityStatus").value("NOT_INITIALIZED"));
        init(5);
        mvc.perform(get(BASE+"/101/availability?quantity=6")).andExpect(status().isOk()).andExpect(jsonPath("$.available").value(false)).andExpect(jsonPath("$.sellerId").doesNotExist()).andExpect(jsonPath("$.totalQuantity").doesNotExist());
        String buyer=user(25,"buyer@example.test","CUSTOMER");
        mvc.perform(post(BASE+"/availability/batch").header("Authorization",buyer).contentType(MediaType.APPLICATION_JSON).content("""
          {"items":[{"productId":101,"quantity":3},{"productId":102,"quantity":1}]}
          """)).andExpect(status().isOk()).andExpect(jsonPath("$.allAvailable").value(false));
        CATEGORY_ACTIVE.set(false);mvc.perform(get(BASE+"/101/availability")).andExpect(status().isNotFound());
        CATEGORY_ACTIVE.set(true);CATALOG_STATUS.set("INACTIVE");mvc.perform(get(BASE+"/101/availability")).andExpect(status().isNotFound());
        PRODUCT_STATUS.set(503);mvc.perform(get(BASE+"/101/availability")).andExpect(status().isServiceUnavailable());
        USER_STATUS.set(503);mvc.perform(get(BASE+"/101").header("Authorization",buyer)).andExpect(status().isServiceUnavailable());
    }
    @Test void reservationTransitionsAndExpiry()throws Exception{
        init(10);UUID a=reserve(3,"order-1","a"),b=reserve(4,"order-2","b");stock(10,7);
        assertEquals(200,inventory.transition(a,true,"confirm",ORDER).status());
        assertEquals(200,inventory.transition(a,true,"confirm-again",ORDER).status());stock(7,4);
        assertEquals(200,inventory.transition(b,false,"release",ORDER).status());
        assertEquals(200,inventory.transition(b,false,"release-again",ORDER).status());stock(7,0);
        assertEquals(409,assertThrows(InventoryException.class,()->inventory.transition(a,false,"bad",ORDER)).status());
        UUID c=reserve(5,"order-3","c");clock.advance(Duration.ofMinutes(16));
        PRODUCT_STATUS.set(503);
        assertEquals(409,inventory.transition(c,true,"expired",ORDER).status());stock(7,0);
        assertEquals(ReservationStatus.EXPIRED,inventory.reservation(c,ORDER).status());assertFalse(tx.expire(c));
        assertEquals(1,movement(StockMovementType.STOCK_DEDUCTED));assertEquals(1,movement(StockMovementType.RESERVATION_EXPIRED));
    }
    @Test void internalAuthenticationAndResourceOwner()throws Exception{
        init(10);String customer=user(25,"buyer@example.test","CUSTOMER");
        String body="""
          {"productId":101,"quantity":2,"referenceId":"ORDER-1","requesterId":25}
          """;
        mvc.perform(post(BASE+"/internal/reservations").header("Authorization",customer).header("X-Internal-Service","order-service").header("Idempotency-Key","r").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(post(BASE+"/internal/reservations").header("Authorization",serviceToken("inventory:read")).header("Idempotency-Key","r").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(post(BASE+"/internal/reservations").header("Authorization",serviceToken("inventory:reserve inventory:read")).header("Idempotency-Key","r").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
        var id=reservations.findAll().get(0).getReservationId();stock(10,2);
        assertEquals(403,assertThrows(InventoryException.class,()->inventory.reservation(id,new com.lg.ecommerce.inventory.security.ServicePrincipal("order-service",Set.of("inventory:read")))).status());
    }
    @Test void invalidInputsAndDuplicateReference()throws Exception{
        init(10);String seller=user(10,"seller@example.test","SELLER");
        mvc.perform(post(BASE+"/101/stock/add").header("Authorization",seller).header("Idempotency-Key","add").contentType(MediaType.APPLICATION_JSON).content("""
          {"quantity":1,"reason":"stock","sellerId":99}
          """)).andExpect(status().isBadRequest());
        mvc.perform(get(BASE+"/101/availability?quantity=0")).andExpect(status().isBadRequest());
        mvc.perform(get(BASE+"/101/availability?quantity=1&quantity=2")).andExpect(status().isBadRequest());
        mvc.perform(get(BASE+"/my-inventory?sort=foo,asc").header("Authorization",seller)).andExpect(status().isBadRequest());
        reserve(2,"ref","r1");
        assertEquals(409,assertThrows(InventoryException.class,()->reserve(2,"ref","r2")).status());
        stock(10,2);
        assertEquals(400,assertThrows(InventoryException.class,()->inventory.adjust(101,new AdjustmentRequest(Integer.MAX_VALUE,"overflow"),true,"overflow",SELLER)).status());
    }
    @Test void rejectedJwt()throws Exception{
        String seller=user(10,"seller@example.test","SELLER");
        mvc.perform(get(BASE+"/101").header("Authorization",seller+"x")).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE+"/101").header("X-User-Id","10").header("X-User-Role","ADMIN")).andExpect(status().isUnauthorized());
        var now=Instant.now();
        for(var token:List.of(
           io.jsonwebtoken.Jwts.builder().issuer("wrong").subject("seller@example.test").claim("role","SELLER").issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(30))).signWith(com.lg.ecommerce.inventory.security.ServiceTokens.key(USER_KEY),io.jsonwebtoken.Jwts.SIG.HS256).compact(),
           io.jsonwebtoken.Jwts.builder().issuer("lg-ecommerce-user-service").subject("seller@example.test").claim("role","SELLER").issuedAt(Date.from(now.minusSeconds(60))).expiration(Date.from(now.minusSeconds(30))).signWith(com.lg.ecommerce.inventory.security.ServiceTokens.key(USER_KEY),io.jsonwebtoken.Jwts.SIG.HS256).compact())){
            mvc.perform(get(BASE+"/101").header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
        }
    }
    @Test void initializationAndVisibilityEdges()throws Exception{
        String seller=user(10,"seller@example.test","SELLER");
        mvc.perform(post(BASE).header("Authorization",seller).header("Idempotency-Key","zero").contentType(MediaType.APPLICATION_JSON).content("""
          {"productId":101,"initialQuantity":0}
          """)).andExpect(status().isCreated()).andExpect(jsonPath("$.availableQuantity").value(0));
        mvc.perform(get(BASE+"/101/availability")).andExpect(status().isOk()).andExpect(jsonPath("$.availabilityStatus").value("OUT_OF_STOCK"));
        mvc.perform(post(BASE).header("Authorization",seller).header("Idempotency-Key","negative").contentType(MediaType.APPLICATION_JSON).content("""
          {"productId":102,"initialQuantity":-1}
          """)).andExpect(status().isBadRequest());
        mvc.perform(post(BASE).header("Authorization",seller).header("Idempotency-Key","unknown").contentType(MediaType.APPLICATION_JSON).content("""
          {"productId":999,"initialQuantity":1}
          """)).andExpect(status().isNotFound());
        CATALOG_STATUS.set("DELETED");
        mvc.perform(get(BASE+"/101/availability")).andExpect(status().isNotFound());
        mvc.perform(post(BASE).header("Authorization",seller).header("Idempotency-Key","deleted").contentType(MediaType.APPLICATION_JSON).content("""
          {"productId":102,"initialQuantity":1}
          """)).andExpect(status().isNotFound());
    }
    @Test void constraintAndFailedTransaction(){
        init(10);assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->inventories.saveAndFlush(new com.lg.ecommerce.inventory.entity.Inventory(101,10,5,tx.now())));
        long before=operations.count();
        assertEquals(409,assertThrows(InventoryException.class,()->inventory.reserve(new ReserveRequest(101L,11,"too-many",25L),"too-many",ORDER)).status());
        assertEquals(before,operations.count());assertEquals(0,reservations.count());stock(10,0);
    }
    @Test void abortBeforeReserveSealsExactRequest()throws Exception{
        init(10);var req=new ReserveRequest(101L,2,"abort-ref",25L);
        var result=inventory.abortReservation(req,"seal",ORDER);
        assertEquals(409,result.status());assertTrue(result.json().contains("reservationAborted"));
        assertEquals(result,inventory.reserve(req,"seal",ORDER));
        assertEquals(result,inventory.abortReservation(req,"seal",ORDER));
        assertEquals(0,reservations.count());stock(10,0);
        assertEquals(409,assertThrows(InventoryException.class,()->inventory.reserve(new ReserveRequest(101L,3,"abort-ref",25L),"seal",ORDER)).status());
    }
    @Test void abortAfterReserveReplaysReservationAndNeedsReleaseScope()throws Exception{
        init(10);var req=new ReserveRequest(101L,2,"reserved-ref",25L);
        var first=inventory.reserve(req,"winner",ORDER);assertEquals(201,first.status());
        PRODUCT_STATUS.set(503);
        assertEquals(first,inventory.abortReservation(req,"winner",ORDER));stock(10,2);
        var reserveOnly=new com.lg.ecommerce.inventory.security.ServicePrincipal("dev-order-service",Set.of("inventory:reserve"));
        assertEquals(403,assertThrows(InventoryException.class,()->inventory.abortReservation(req,"winner",reserveOnly)).status());
        mvc.perform(post(BASE+"/internal/reservations/abort").header("Authorization",user(10,"seller@example.test","SELLER")).header("Idempotency-Key","no").contentType(MediaType.APPLICATION_JSON).content("""
          {"productId":101,"quantity":1,"referenceId":"no","requesterId":25}
          """)).andExpect(status().isForbidden());
    }

@org.springframework.beans.factory.annotation.Autowired
    com.lg.ecommerce.inventory.events.OutboxRepository eventRows;
    @Test void reservationFactsDoNotDuplicateDeduction(){
        long before=eventRows.count();
        init(10);
        UUID id=reserve(3,"s9-stock","reserve-s9");
        assertEquals(200,inventory.transition(id,true,"confirm-s9",ORDER).status());
        assertEquals(200,inventory.transition(id,true,"confirm-s9-other",ORDER).status());
        stock(7,0);
        assertEquals(before+3,eventRows.count()); // initialize, reserve, one deduction
        assertEquals(1,movement(StockMovementType.STOCK_DEDUCTED));
    }
}
