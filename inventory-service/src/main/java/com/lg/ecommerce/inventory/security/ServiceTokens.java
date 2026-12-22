package com.lg.ecommerce.inventory.security;

import io.jsonwebtoken.*;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.util.*;
import java.time.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.time.Clock;

@Component
public class ServiceTokens {
    private final JwtParser inbound;
    private final SecretKey productKey;
    private final String productIssuer;
    private final boolean allowDev;
    private final Clock clock;
    public static SecretKey key(String raw){
        byte[] bytes=Base64.getDecoder().decode(raw);
        if(bytes.length<32)throw new IllegalArgumentException("Service key must be at least 256 bits");
        return new SecretKeySpec(bytes,"HmacSHA256");
    }
    public ServiceTokens(@Value("${inventory.service-token.secret}") String incoming,
        @Value("${inventory.service-token.issuer}") String issuer,
        @Value("${inventory.product-token.secret}") String outgoing,
        @Value("${inventory.product-token.issuer}") String productIssuer,
        @Value("${jwt.secret}") String userSecret,
        @Value("${inventory.service-token.allow-dev:false}") boolean allowDev,Clock clock){
        var inKey=key(incoming); productKey=key(outgoing);
        if(Arrays.equals(inKey.getEncoded(),productKey.getEncoded()) || Arrays.equals(inKey.getEncoded(),key(userSecret).getEncoded()) || Arrays.equals(productKey.getEncoded(),key(userSecret).getEncoded()))
            throw new IllegalArgumentException("User, inventory and product signing keys must be distinct");
        inbound=Jwts.parser().verifyWith(inKey).requireIssuer(issuer).requireAudience("inventory-service").clock(()->Date.from(clock.instant())).build();
        this.productIssuer=productIssuer;this.allowDev=allowDev;this.clock=clock;
    }
    public ServicePrincipal validate(String token){
        var signed=inbound.parseSignedClaims(token);
        Claims c=signed.getPayload();
        if(!"HS256".equals(signed.getHeader().getAlgorithm()) || c.getIssuedAt()==null || c.getExpiration()==null
         || c.getIssuedAt().toInstant().isAfter(clock.instant().plusSeconds(5))
         || c.getExpiration().getTime()-c.getIssuedAt().getTime()>300000L || !c.getExpiration().after(c.getIssuedAt())
         || !("order-service".equals(c.getSubject()) || (allowDev && "dev-order-service".equals(c.getSubject()))))
            throw new JwtException("Invalid service credentials");
        String scope=c.get("scope",String.class);
        if(scope==null || scope.isBlank())throw new JwtException("Scope required");
        Set<String> scopes=new HashSet<>(Arrays.asList(scope.split(" ")));
        if(!Set.of("inventory:reserve","inventory:read","inventory:confirm","inventory:release","inventory:availability","inventory:stock-read").containsAll(scopes))
            throw new JwtException("Unsupported scope");
        return new ServicePrincipal(c.getSubject(),Set.copyOf(scopes));
    }
    public String productToken(){
        Instant now=clock.instant();
        return Jwts.builder().issuer(productIssuer).subject("inventory-service").audience().add("product-service").and()
            .issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(60))).claim("scope","product:inventory-metadata")
            .signWith(productKey,Jwts.SIG.HS256).compact();
    }
}
