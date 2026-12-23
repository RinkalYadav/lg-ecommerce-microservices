package com.lg.ecommerce.order.security;
import io.jsonwebtoken.Jwts;
import javax.crypto.spec.SecretKeySpec;
import java.time.Clock;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
@Component
public class InventoryTokens {
 private final SecretKeySpec key;private final Clock clock;private final String issuer;
 public InventoryTokens(@Value("${order.inventory.secret}")String secret,@Value("${order.inventory.issuer:lg-ecommerce-internal}")String issuer,
 @Value("${jwt.secret}")String userKey,Clock clock){
  byte[] b=Base64.getDecoder().decode(secret);if(b.length<32||Arrays.equals(b,Base64.getDecoder().decode(userKey))||issuer.isBlank())throw new IllegalArgumentException("Distinct Inventory service signing key required");
  this.key=new SecretKeySpec(b,"HmacSHA256");this.issuer=issuer;this.clock=clock;
 }
 public String token(String scope){
  if(!Set.of("inventory:reserve","inventory:read","inventory:release","inventory:confirm").contains(scope))throw new IllegalArgumentException("Invalid Inventory scope");
  var now=clock.instant();return Jwts.builder().issuer(issuer).subject("order-service").audience().add("inventory-service").and().claim("scope",scope)
   .issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(60))).signWith(key,Jwts.SIG.HS256).compact();
 }
}
