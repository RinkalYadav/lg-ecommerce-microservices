package com.lg.ecommerce.order.security;
import io.jsonwebtoken.Jwts;
import javax.crypto.spec.SecretKeySpec;
import java.util.*;
import java.time.Instant;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.util.matcher.RequestMatcher;
public final class InternalServiceFilter extends OncePerRequestFilter {
 private final RequestMatcher paths; private final String secret,userSecret; private final JwtValidationService userJwt;
 public InternalServiceFilter(RequestMatcher paths,String secret,String userSecret,JwtValidationService userJwt){this.paths=paths;this.secret=secret;this.userSecret=userSecret;this.userJwt=userJwt;}
 @Override protected boolean shouldNotFilter(HttpServletRequest r){return !paths.matches(r);}
 @Override protected void doFilterInternal(HttpServletRequest r,HttpServletResponse response,FilterChain chain)throws IOException,ServletException{
  try{
   var h=Collections.list(r.getHeaders("Authorization"));if(h.size()!=1||!h.get(0).startsWith("Bearer "))throw new IllegalArgumentException();
   byte[] key=Base64.getDecoder().decode(secret);if(key.length<32||Arrays.equals(key,Base64.getDecoder().decode(userSecret)))throw new IllegalArgumentException();
   var jwt=Jwts.parser().verifyWith(new SecretKeySpec(key,"HmacSHA256")).requireIssuer("lg-ecommerce-internal").requireAudience("order-service").requireSubject("payment-service").build().parseSignedClaims(h.get(0).substring(7));
   var c=jwt.getPayload();if(!"HS256".equals(jwt.getHeader().getAlgorithm())||c.getIssuedAt()==null||c.getExpiration()==null||c.getIssuedAt().toInstant().isAfter(Instant.now().plusSeconds(5))||c.getExpiration().getTime()-c.getIssuedAt().getTime()>120000L||!c.getExpiration().after(c.getIssuedAt()))throw new IllegalArgumentException();
   String scope=c.get("scope",String.class);String expected=("GET".equals(r.getMethod())?"order:context":r.getRequestURI().endsWith("/capture")?"order:capture":r.getRequestURI().endsWith("/refund")?"order:refund":r.getRequestURI().endsWith("/expire")?"order:expire":"DENIED");
   if("DENIED".equals(expected)||!expected.equals(scope)){AuthenticationFilter.error(response,403);return;}
   var context=SecurityContextHolder.createEmptyContext();context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated("payment-service",null,List.of(new SimpleGrantedAuthority("TRUSTED_INTERNAL"))));SecurityContextHolder.setContext(context);
  }catch(RuntimeException e){int status=401;try{String bearer=r.getHeader("Authorization");if(bearer!=null&&bearer.startsWith("Bearer ")){userJwt.validateToken(bearer.substring(7));status=403;}}catch(RuntimeException ignored){}AuthenticationFilter.error(response,status);return;}
  chain.doFilter(r,response);
 }
}
