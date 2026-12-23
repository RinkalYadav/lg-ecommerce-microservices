package com.lg.ecommerce.order.orchestration;
import com.lg.ecommerce.order.repository.OrderRepository;
import com.lg.ecommerce.order.enums.OrderStatus;
import java.util.*;
import java.time.Instant;
import java.util.Date;
import io.jsonwebtoken.Jwts;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.client.RestClient;
@Component
public class CartCleanupWorker{
 private final OrderTransactions tx;private final OrderRepository orders;private final RestClient client;private final String secret;private final boolean enabled;
 public CartCleanupWorker(OrderTransactions tx,OrderRepository orders,@LoadBalanced RestClient.Builder builder,@Value("${order.cart.secret:}")String secret,@Value("${order.recovery.enabled:true}")boolean enabled){
  this.tx=tx;this.orders=orders;this.client=builder.clone().baseUrl("http://cart-service").build();this.secret=secret;this.enabled=enabled;}
 public record Result(String result){}
 public void run(long id){try{var context=tx.cleanupContext(id);if(context.isEmpty())return;var c=context.get();byte[] k=Base64.getDecoder().decode(secret);if(k.length<32)return;
  Instant now=Instant.now();String token=Jwts.builder().issuer("lg-ecommerce-internal").subject("order-service").audience().add("cart-service").and().claim("scope","cart:cleanup").issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(60))).signWith(new SecretKeySpec(k,"HmacSHA256"),Jwts.SIG.HS256).compact();
  var r=client.post().uri("/api/cart/internal/cleanup").headers(h->{h.setBearerAuth(token);h.set("Idempotency-Key","paid:"+c.orderNumber());}).body(Map.of("customerId",c.customerId(),"cartId",c.cartId(),"cartVersion",c.cartVersion(),"orderNumber",c.orderNumber())).retrieve().body(Result.class);
  if(r!=null)tx.cleanupComplete(id,r.result());
 }catch(RuntimeException e){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Paid cart cleanup pending");}}
 @Scheduled(fixedDelayString="${order.recovery.interval-ms:30000}") public void scan(){if(enabled&&!secret.isBlank())orders.dueCleanup(OrderStatus.CONFIRMED,PageRequest.of(0,100)).forEach(this::run);}
}
