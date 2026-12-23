package com.lg.ecommerce.cart.integration;

import com.lg.ecommerce.cart.CartServiceApplication;
import com.lg.ecommerce.cart.dto.request.*;
import com.lg.ecommerce.cart.enums.OperationType;
import com.lg.ecommerce.cart.entity.Cart;
import com.lg.ecommerce.cart.client.ProductDetails;
import com.lg.ecommerce.cart.service.OperationKey;
import com.lg.ecommerce.cart.exception.CartException;
import com.lg.ecommerce.cart.security.CustomerPrincipal;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import javax.crypto.spec.SecretKeySpec;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.http.MediaType;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest(classes=CartServiceApplication.class)
@ActiveProfiles("test")
@AutoConfigureMockMvc
class CartIntegrationTest extends CartTestSupport {
    @DynamicPropertySource static void db(DynamicPropertyRegistry r){isolatedH2(r,"cart_http_test");}
    @Autowired MockMvc mvc;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    private static final String BASE="/api/cart";
    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder req){return req.header("Authorization","Bearer "+customer.bearerToken());}
    private MockHttpServletRequestBuilder addRequest(long product,int qty,String key){
        return auth(post(BASE+"/items")).header("Idempotency-Key",key).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(new AddItemRequest(product,qty)));
    }
    @Test void healthSwaggerAndEmptyCart()throws Exception{
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andExpect(jsonPath("$.paths['/api/cart']").exists());
        mvc.perform(get(BASE+"/test")).andExpect(status().isUnauthorized());
        mvc.perform(auth(get(BASE+"/test"))).andExpect(status().isOk()).andExpect(jsonPath("$.message").value("Cart Service is running"));
        mvc.perform(auth(get(BASE))).andExpect(status().isOk()).andExpect(jsonPath("$.cartId").doesNotExist()).andExpect(jsonPath("$.totalAmount").value(0)).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(auth(post(BASE+"/validate"))).andExpect(status().isOk()).andExpect(jsonPath("$.valid").value(false));assertEquals(0,carts.count());
        mvc.perform(auth(delete(BASE))).andExpect(status().isNoContent());assertEquals(0,carts.count());
    }
    @Test void addIncrementUpdatePriceAndTotal()throws Exception{
        var first=mvc.perform(addRequest(101,2,"add")).andExpect(status().isCreated()).andExpect(jsonPath("$.quantity").value(2)).andReturn().getResponse().getContentAsString();
        assertEquals(first,mvc.perform(addRequest(101,2,"add")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertEquals(2,quantity(101));mvc.perform(addRequest(101,3,"increment")).andExpect(status().isOk()).andExpect(jsonPath("$.quantity").value(5));
        assertEquals(5,LAST_QUANTITY.get());assertEquals(1,items.count());assertEquals(1,carts.count());
        PRICES.put(101L,new BigDecimal("80.25"));
        mvc.perform(auth(get(BASE))).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].priceChanged").value(true)).andExpect(jsonPath("$.totalAmount").value(401.25));
        assertEquals(0,item(101).unitPriceSnapshot().compareTo(new BigDecimal("100.00")));assertEquals("Bearer "+customer.bearerToken(),BATCH_BEARER.get());assertEquals("Bearer "+customer.bearerToken(),USER_BEARER.get());
        long version=reader.snapshot(customer.id()).version();long itemId=item(101).itemId();
        mvc.perform(auth(patch(BASE+"/items/"+itemId)).header("Idempotency-Key","update").header("If-Match",Long.toString(version)).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(Map.of("quantity",4)))).andExpect(status().isOk()).andExpect(jsonPath("$.quantity").value(4));
        mvc.perform(auth(patch(BASE+"/items/"+itemId)).header("Idempotency-Key","update").header("If-Match",Long.toString(version)).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(Map.of("quantity",4)))).andExpect(status().isOk()).andExpect(jsonPath("$.quantity").value(4));
        assertEquals(4,quantity(101));assertEquals(4,LAST_QUANTITY.get());
        assertEquals(0,item(101).unitPriceSnapshot().compareTo(new BigDecimal("80.25")));assertTrue(reader.snapshot(customer.id()).version()>version);
        mvc.perform(auth(get(BASE+"/total"))).andExpect(status().isOk()).andExpect(jsonPath("$.totalAmount").value(321.00));
        mvc.perform(auth(post(BASE+"/validate"))).andExpect(status().isOk()).andExpect(jsonPath("$.valid").value(true));
        mvc.perform(auth(patch(BASE+"/items/"+itemId)).header("Idempotency-Key","stale").header("If-Match",Long.toString(version)).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(Map.of("quantity",1)))).andExpect(status().isConflict());
    }
    @Test void stockAndVisibilityRules()throws Exception{
        STOCK.put(101L,3);mvc.perform(addRequest(101,2,"a")).andExpect(status().isCreated());
        mvc.perform(addRequest(101,2,"b")).andExpect(status().isConflict());assertEquals(4,LAST_QUANTITY.get());assertEquals(2,quantity(101));
        UNINITIALIZED.add(102L);mvc.perform(addRequest(102,1,"uninit")).andExpect(status().isConflict());
        mvc.perform(addRequest(999,1,"missing")).andExpect(status().isNotFound());
        HIDDEN.add(101L);
        mvc.perform(auth(get(BASE))).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].availabilityStatus").value("PRODUCT_UNAVAILABLE")).andExpect(jsonPath("$.pricingComplete").value(false)).andExpect(jsonPath("$.totalAmount").doesNotExist());
        mvc.perform(auth(post(BASE+"/validate"))).andExpect(status().isOk()).andExpect(jsonPath("$.valid").value(false));
        mvc.perform(auth(patch(BASE+"/items/"+item(101).itemId())).header("Idempotency-Key","bad-hidden").contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(Map.of("quantity",1)))).andExpect(status().isNotFound());
        PRODUCT_STATUS.set(503);INVENTORY_STATUS.set(503);
        mvc.perform(auth(delete(BASE+"/items/"+item(101).itemId()))).andExpect(status().isNoContent());assertEquals(0,items.count());assertEquals(1,carts.count());
    }
    @Test void limitsValidationAndIdempotency()throws Exception{
        mvc.perform(addRequest(0,1,"bad")).andExpect(status().isBadRequest());
        mvc.perform(addRequest(101,0,"bad")).andExpect(status().isBadRequest());
        mvc.perform(addRequest(101,Integer.MAX_VALUE,"bad")).andExpect(status().isConflict());
        mvc.perform(auth(post(BASE+"/items")).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(Map.of("productId",101,"quantity",1)))).andExpect(status().isBadRequest());
        mvc.perform(auth(post(BASE+"/items")).header("Idempotency-Key","extra").contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(Map.of("productId",101,"quantity",1,"price",2,"customerId",90)))).andExpect(status().isBadRequest());
        mvc.perform(addRequest(101,8,"a")).andExpect(status().isCreated());
        mvc.perform(addRequest(101,1,"a")).andExpect(status().isConflict());
        mvc.perform(addRequest(102,3,"b")).andExpect(status().isCreated());
        mvc.perform(addRequest(103,2,"c")).andExpect(status().isConflict());assertEquals(2,items.count());
        mvc.perform(addRequest(103,1,"c")).andExpect(status().isCreated());
        mvc.perform(addRequest(104,1,"d")).andExpect(status().isConflict());assertEquals(3,items.count());
        mvc.perform(auth(get(BASE+"?customerId=999"))).andExpect(status().isBadRequest());
        mvc.perform(auth(patch(BASE+"/items/"+item(101).itemId())).header("Idempotency-Key","zero").contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(Map.of("quantity",0)))).andExpect(status().isBadRequest());
        var old=add(101,8,"a");assertEquals(201,old.status());mvc.perform(auth(delete(BASE))).andExpect(status().isNoContent());assertEquals(0,items.count());
        assertEquals(old,add(101,8,"a"));assertEquals(0,items.count());
    }
    @Test void ownershipAndCurrentRoles()throws Exception{
        add(101,1,"a");long itemId=item(101).itemId();
        var other=principal(11,"other@example.test","CUSTOMER");String bearer="Bearer "+other.bearerToken();
        mvc.perform(get(BASE).header("Authorization",bearer).header("X-User-Id","10")).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(patch(BASE+"/items/"+itemId).header("Authorization",bearer).header("X-User-Role","ADMIN").header("Idempotency-Key","cross").contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(Map.of("quantity",5)))).andExpect(status().isNotFound());
        mvc.perform(delete(BASE+"/items/"+itemId).header("Authorization",bearer)).andExpect(status().isNotFound());assertEquals(1,quantity(101));
        for(String role:List.of("SELLER","ADMIN")){
            var p=principal(20,role+"@example.test",role);mvc.perform(get(BASE).header("Authorization","Bearer "+p.bearerToken())).andExpect(status().isForbidden());
        }
        String auth="Bearer "+customer.bearerToken();ACCOUNTS.put(auth,profile(10,"buyer@example.test","SELLER",true));
        mvc.perform(get(BASE).header("Authorization",auth)).andExpect(status().isForbidden());
        ACCOUNTS.put(auth,profile(10,"buyer@example.test","CUSTOMER",false));mvc.perform(get(BASE).header("Authorization",auth)).andExpect(status().isUnauthorized());
        ACCOUNTS.remove(auth);mvc.perform(get(BASE).header("Authorization",auth)).andExpect(status().isUnauthorized());
    }
    @Test void malformedAndInvalidJwt()throws Exception{
        mvc.perform(get(BASE).header("X-User-Id","10").header("X-User-Role","CUSTOMER")).andExpect(status().isUnauthorized());
        byte[] key=Base64.getDecoder().decode(KEY);var now=Instant.now();
        String expired=Jwts.builder().issuer(ISSUER).subject("buyer@example.test").claim("role","CUSTOMER").issuedAt(Date.from(now.minusSeconds(60))).expiration(Date.from(now.minusSeconds(10))).signWith(new SecretKeySpec(key,"HmacSHA256"),Jwts.SIG.HS256).compact();
        String wrongIssuer=claims("buyer@example.test","CUSTOMER").issuer("wrong").signWith(new SecretKeySpec(key,"HmacSHA256"),Jwts.SIG.HS256).compact();
        byte[] wrong=key.clone();wrong[0]^=1;String wrongKey=claims("buyer@example.test","CUSTOMER").signWith(new SecretKeySpec(wrong,"HmacSHA256"),Jwts.SIG.HS256).compact();
        String wrongAlg=claims("buyer@example.test","CUSTOMER").signWith(new SecretKeySpec(key,"HmacSHA512"),Jwts.SIG.HS512).compact();
        String internal=Jwts.builder().issuer("lg-ecommerce-internal").subject("inventory-service").issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(60))).signWith(new SecretKeySpec(wrong,"HmacSHA256"),Jwts.SIG.HS256).compact();
        for(String token:List.of("malformed",expired,wrongIssuer,wrongKey,wrongAlg,internal,customer.bearerToken()+"x"))mvc.perform(get(BASE).header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
    }
    @Test void degradedPricingAndAvailability()throws Exception{
        add(101,1,"a");add(102,2,"b");INVENTORY_STATUS.set(503);
        mvc.perform(auth(get(BASE))).andExpect(status().isOk()).andExpect(jsonPath("$.pricingComplete").value(true)).andExpect(jsonPath("$.totalAmount").value(300.00)).andExpect(jsonPath("$.allItemsAvailable").value(false)).andExpect(jsonPath("$.availabilityComplete").value(false));
        mvc.perform(auth(post(BASE+"/validate"))).andExpect(status().isServiceUnavailable());
        INVENTORY_STATUS.set(200);PRODUCT_STATUS.set(503);
        mvc.perform(auth(get(BASE))).andExpect(status().isOk()).andExpect(jsonPath("$.pricingComplete").value(false)).andExpect(jsonPath("$.totalAmount").doesNotExist());
        mvc.perform(addRequest(103,1,"c")).andExpect(status().isServiceUnavailable());
        PRODUCT_STATUS.set(200);CURRENCY.set("USD");
        mvc.perform(auth(get(BASE))).andExpect(status().isOk()).andExpect(jsonPath("$.pricingComplete").value(false));
        mvc.perform(addRequest(103,1,"currency")).andExpect(status().isBadRequest());
        USER_STATUS.set(503);mvc.perform(auth(get(BASE))).andExpect(status().isServiceUnavailable());
        assertEquals(2,items.count());
    }
    @Test void downstreamAuthorizationAndBadResponse()throws Exception{
        INVALID_PRODUCT.set(true);mvc.perform(addRequest(101,1,"bad")).andExpect(status().isServiceUnavailable());INVALID_PRODUCT.set(false);
        INVALID_INVENTORY.set(true);mvc.perform(addRequest(101,1,"bad")).andExpect(status().isServiceUnavailable());INVALID_INVENTORY.set(false);
        INVENTORY_STATUS.set(403);mvc.perform(addRequest(101,1,"bad")).andExpect(status().isServiceUnavailable());INVENTORY_STATUS.set(200);
        PRODUCT_STATUS.set(401);mvc.perform(addRequest(101,1,"bad")).andExpect(status().isServiceUnavailable());PRODUCT_STATUS.set(200);
        assertEquals(0,carts.count());assertEquals(0,operations.count());
    }
    @Test void remoteTimeoutsFailClosed()throws Exception{
        for(String remote:List.of("user","product","inventory")){
            DELAY_SERVICE.set(remote);mvc.perform(addRequest(101,1,"timeout-"+remote)).andExpect(status().isServiceUnavailable());
        }
        assertEquals(0,carts.count());assertEquals(0,operations.count());
    }
    @Test void databaseConstraintsAndRollback(){
        add(101,2,"a");
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->carts.saveAndFlush(new Cart(customer.id(),LocalDateTime.now())));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->jdbc.update("update cart_items set quantity=0 where id=?",item(101).itemId()));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->jdbc.update("insert into cart_items (cart_id,product_id,seller_id,product_name,sku,quantity,unit_price_snapshot,currency,version,created_at,updated_at) select cart_id,product_id,seller_id,product_name,sku,quantity,unit_price_snapshot,currency,version,created_at,updated_at from cart_items where id=?",item(101).itemId()));
        assertEquals(2,quantity(101));assertEquals(1,carts.count());assertEquals(1,operations.count());
        var snapshot=reader.snapshot(99);var key=OperationKey.of(99,OperationType.ADD,"rollback","101:1");
        var badProduct=new ProductDetails(101L,"X".repeat(201),"sku",10L,new BigDecimal("100.00"),"INR","ACTIVE",new ProductDetails.Category(1L,"Cat"));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->tx.add(key,snapshot,badProduct,1,1));
        assertEquals(1,carts.count());assertEquals(1,items.count());assertEquals(1,operations.count());
    }
    @Test void sprint8ConditionalPaidCleanup()throws Exception{
        mvc.perform(addRequest(101,1,"first")).andExpect(status().isCreated());
        var original=reader.snapshot(customer.id());
        mvc.perform(addRequest(101,1,"newer")).andExpect(status().isOk());
        var stale=OperationKey.of(customer.id(),OperationType.ORDER_CLEANUP,"paid-stale","order1");
        var skipped=tx.cleanupPaidOrder(stale,original.cartId(),original.version());
        assertEquals("SKIPPED_VERSION",JSON.readTree(skipped.json()).path("result").asText());
        assertEquals(2,quantity(101));
        var current=reader.snapshot(customer.id());
        var key=OperationKey.of(customer.id(),OperationType.ORDER_CLEANUP,"paid-current","order2");
        var cleared=tx.cleanupPaidOrder(key,current.cartId(),current.version());
        assertEquals("CLEARED",JSON.readTree(cleared.json()).path("result").asText());
        assertEquals(0,items.count());
        assertEquals(cleared.json(),tx.cleanupPaidOrder(key,current.cartId(),current.version()).json());
        mvc.perform(auth(post(BASE+"/internal/cleanup"))).andExpect(status().isForbidden());
    }
}
