package com.lg.ecommerce.product.unit;

import com.lg.ecommerce.product.client.CurrentAccountClient;
import com.lg.ecommerce.product.exception.*;
import com.lg.ecommerce.product.security.JwtValidationService;
import io.jsonwebtoken.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import javax.crypto.spec.SecretKeySpec;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class JwtAndAccountUnitTest {
    @Test void validatesSignatureIssuerAndRequiredClaims() {
        byte[] bytes=new byte[64]; Arrays.fill(bytes,(byte)5);
        var key=new SecretKeySpec(bytes,"HmacSHA256");
        var jwt=new JwtValidationService(Base64.getEncoder().encodeToString(bytes),"issuer");
        Instant now=Instant.now();
        var builder=Jwts.builder().subject("seller@example.test").issuer("issuer")
                .claim("role","SELLER").issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(60)));
        assertEquals("seller@example.test",jwt.validateToken(builder.signWith(key,Jwts.SIG.HS256).compact()).getSubject());
        assertThrows(JwtException.class,()->jwt.validateToken(builder.issuer("other").signWith(key,Jwts.SIG.HS256).compact()));
        assertThrows(JwtException.class,()->jwt.validateToken("bad.token"));
    }

    @Test void verifiesCurrentAccountAndForwardsBearer() {
        var builder=RestClient.builder();
        var server=MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://user-service/api/users/me")).andExpect(header("Authorization","Bearer fixture"))
                .andRespond(withSuccess("""
                        {"id":5,"email":"seller@example.test","role":"CUSTOMER","enabled":true}
                        """,MediaType.APPLICATION_JSON));
        var client=new CurrentAccountClient(builder);
        var account=client.verify("fixture","seller@example.test");
        assertEquals(5L,account.id());
        assertEquals("CUSTOMER",account.role());
        server.verify();
    }

    @Test void failClosedWhenUserServiceUnavailable() {
        var builder=RestClient.builder();
        var server=MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://user-service/api/users/me"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        var client=new CurrentAccountClient(builder);
        assertThrows(AccountUnavailableException.class,()->client.verify("fixture","seller@example.test"));
        server.verify();
    }

    @Test void rejectsDisabledAccount() {
        var builder=RestClient.builder();
        var server=MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://user-service/api/users/me"))
                .andRespond(withSuccess("""
                        {"id":5,"email":"seller@example.test","role":"SELLER","enabled":false}
                        """,MediaType.APPLICATION_JSON));
        var client=new CurrentAccountClient(builder);
        assertThrows(AccountInvalidException.class,()->client.verify("fixture","seller@example.test"));
        server.verify();
    }
}
