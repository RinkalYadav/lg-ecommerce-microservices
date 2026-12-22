package com.lg.ecommerce.inventory.unit;

import java.time.Clock;
import com.lg.ecommerce.inventory.security.*;
import io.jsonwebtoken.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import javax.crypto.spec.SecretKeySpec;
import static org.junit.jupiter.api.Assertions.*;

class SecurityValidationTest {
    private static String key(int start,int count){
        byte[] b=new byte[count];for(int i=0;i<count;i++)b[i]=(byte)(start+i);
        return Base64.getEncoder().encodeToString(b);
    }
    private static final String USER=key(0,64), INTERNAL=key(64,32), PRODUCT=key(96,32);
    private JwtBuilder userClaims(){
        var now=Instant.now();
        return Jwts.builder().issuer("lg-ecommerce-user-service").subject("seller@example.test").claim("role","SELLER")
            .issuedAt(Date.from(now.minusSeconds(1))).expiration(Date.from(now.plusSeconds(60)));
    }
    @Test void validAndWrongKey(){
        var jwt=new JwtValidationService(USER,"lg-ecommerce-user-service");
        assertEquals("SELLER",jwt.validateToken(userClaims().signWith(ServiceTokens.key(USER),Jwts.SIG.HS256).compact()).get("role",String.class));
        assertThrows(JwtException.class,()->jwt.validateToken(userClaims().signWith(ServiceTokens.key(PRODUCT),Jwts.SIG.HS256).compact()));
    }
    @Test void unsupportedAlgorithmAndMissingClaims(){
        var jwt=new JwtValidationService(USER,"lg-ecommerce-user-service");
        var key512=new SecretKeySpec(Base64.getDecoder().decode(USER),"HmacSHA512");
        assertThrows(JwtException.class,()->jwt.validateToken(userClaims().signWith(key512,Jwts.SIG.HS512).compact()));
        assertThrows(JwtException.class,()->jwt.validateToken(Jwts.builder().issuer("lg-ecommerce-user-service").subject("test")
            .expiration(Date.from(Instant.now().plusSeconds(60))).signWith(ServiceTokens.key(USER),Jwts.SIG.HS256).compact()));
    }
    @Test void separateServiceScopeAndAudience(){
        Clock clock=Clock.systemUTC();
        var tokens=new ServiceTokens(INTERNAL,"lg-ecommerce-internal",PRODUCT,"lg-ecommerce-internal",USER,true,clock);
        var now=clock.instant();
        var good=Jwts.builder().issuer("lg-ecommerce-internal").subject("dev-order-service").audience().add("inventory-service").and()
            .claim("scope","inventory:reserve").issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(60)))
            .signWith(ServiceTokens.key(INTERNAL),Jwts.SIG.HS256).compact();
        assertTrue(tokens.validate(good).has("inventory:reserve"));assertFalse(tokens.validate(good).has("inventory:confirm"));
        var production=new ServiceTokens(INTERNAL,"lg-ecommerce-internal",PRODUCT,"lg-ecommerce-internal",USER,false,clock);
        assertThrows(JwtException.class,()->production.validate(good));
        assertThrows(JwtException.class,()->tokens.validate(tokens.productToken()));
        assertThrows(IllegalArgumentException.class,()->new ServiceTokens(INTERNAL,"lg-ecommerce-internal",INTERNAL,"lg-ecommerce-internal",USER,true,clock));
    }
}
