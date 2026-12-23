package com.lg.ecommerce.payment.client;
import com.lg.ecommerce.payment.exception.PaymentException;
import io.jsonwebtoken.Jwts;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.*;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
@Component
public class OrderClient{
 public record Context(String orderNumber,long customerId,BigDecimal amount,String currency,String status,String paymentStatus,Instant reservationExpiresAt,String acceptedPaymentNumber,boolean activeHolds,String cartCleanupResult){}
 public record Result(String result){}
 private final RestClient http;private final byte[] secret;
 public OrderClient(@LoadBalanced RestClient.Builder builder,@Value("${payment.order.secret:}")String key,@Value("${jwt.secret}")String userKey){
  http=builder.clone().baseUrl("http://order-service").build();
  secret=key.isBlank()?new byte[0]:Base64.getDecoder().decode(key);if(secret.length!=0&&(secret.length<32||Arrays.equals(secret,Base64.getDecoder().decode(userKey))))throw new IllegalArgumentException("Distinct payment/order key required");
 }
 private String token(String scope){if(secret.length<32)throw PaymentException.unavailable("Order internal authentication not configured");var now=Instant.now();return Jwts.builder().issuer("lg-ecommerce-internal").subject("payment-service").audience().add("order-service").and().claim("scope",scope).issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(60))).signWith(new SecretKeySpec(secret,"HmacSHA256"),Jwts.SIG.HS256).compact();}
 public Context context(String number){try{var c=http.get().uri("/api/orders/internal/{n}/context",number).headers(h->h.setBearerAuth(token("order:context"))).retrieve().body(Context.class);if(c==null||!number.equals(c.orderNumber()))throw new IllegalStateException();return c;}catch(RestClientResponseException e){if(e.getStatusCode().value()==404)throw PaymentException.missing("Order not found");throw PaymentException.unavailable("Order Service unavailable");}catch(RuntimeException e){throw PaymentException.unavailable("Order Service unavailable");}}
 private String call(String n,String op,Map<String,Object> body){try{var result=http.post().uri("/api/orders/internal/{n}/{op}",n,op).headers(h->h.setBearerAuth(token("order:"+op))).body(body).retrieve().body(Result.class);if(result==null||result.result()==null)throw new IllegalStateException();return result.result();}catch(RuntimeException e){throw PaymentException.unavailable("Order settlement unresolved");}}
 public String capture(String order,String payment,long customer,BigDecimal amount,String currency){return call(order,"capture",Map.of("paymentNumber",payment,"customerId",customer,"amount",amount,"currency",currency));}
 public String refund(String order,String payment,long customer,BigDecimal total,String currency){return call(order,"refund",Map.of("paymentNumber",payment,"customerId",customer,"total",total,"currency",currency));}
 public String expire(String order){return call(order,"expire",Map.of());}
}
