package com.lg.ecommerce.product.security;

import io.jsonwebtoken.*;
import javax.crypto.spec.SecretKeySpec;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import java.util.*;
import java.io.IOException;
import java.time.Instant;

// Only the narrow metadata endpoint accepts service credentials.
public final class InventoryMetadataAuthentication extends OncePerRequestFilter {
    public static final org.springframework.security.web.util.matcher.RequestMatcher PATH=
        PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET,"/api/products/internal/{id:[0-9]+}/inventory-metadata");
    private final JwtParser parser;
    public InventoryMetadataAuthentication(String secret,String issuer,String userSecret){
        if(secret.isBlank()){parser=null;return;} // Unconfigured feature fails closed.
        byte[] key=Base64.getDecoder().decode(secret);
        if(key.length<32||Arrays.equals(key,Base64.getDecoder().decode(userSecret)))throw new IllegalArgumentException("Distinct Product inventory signing key required");
        parser=Jwts.parser().verifyWith(new SecretKeySpec(key,"HmacSHA256")).requireIssuer(issuer).requireAudience("product-service").build();
    }
    @Override protected boolean shouldNotFilter(HttpServletRequest r){return !PATH.matches(r);}
    @Override protected void doFilterInternal(HttpServletRequest r,HttpServletResponse s,FilterChain chain)throws ServletException,IOException{
        var headers=Collections.list(r.getHeaders("Authorization"));
        try{
            if(parser==null||headers.size()!=1||!headers.get(0).regionMatches(true,0,"Bearer ",0,7))throw new JwtException("Missing service token");
            String token=headers.get(0).substring(7);
            if(token.isBlank()||token.indexOf(',')>=0||token.chars().anyMatch(Character::isWhitespace))throw new JwtException("Invalid service token");
            var signed=parser.parseSignedClaims(token);Claims c=signed.getPayload();
            if(!"HS256".equals(signed.getHeader().getAlgorithm())||!"inventory-service".equals(c.getSubject())
                ||!"product:inventory-metadata".equals(c.get("scope",String.class))||c.getIssuedAt()==null||c.getExpiration()==null
                ||c.getIssuedAt().toInstant().isAfter(Instant.now().plusSeconds(5))||!c.getExpiration().after(c.getIssuedAt())
                ||c.getExpiration().getTime()-c.getIssuedAt().getTime()>300000L)throw new JwtException("Invalid service claims");
            var context=SecurityContextHolder.createEmptyContext();
            context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated("inventory-service",null,List.of(new SimpleGrantedAuthority("product:inventory-metadata"))));
            SecurityContextHolder.setContext(context);
        }catch(JwtException|IllegalArgumentException ex){
            SecurityContextHolder.clearContext();s.setStatus(401);s.setContentType("application/json");s.setHeader("WWW-Authenticate","Bearer");
            s.getWriter().write("""
                {"status":401,"message":"Invalid or expired service token"}
                """);return;
        }
        chain.doFilter(r,s);
    }
}
