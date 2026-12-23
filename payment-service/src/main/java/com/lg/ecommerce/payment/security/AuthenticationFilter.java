package com.lg.ecommerce.payment.security;

import com.lg.ecommerce.payment.client.CurrentAccountClient;
import com.lg.ecommerce.payment.exception.PaymentException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.*;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
public class AuthenticationFilter extends OncePerRequestFilter{
    private final JwtValidationService jwt;
    private final CurrentAccountClient accounts;
    private final RequestMatcher publicPaths;
    public AuthenticationFilter(JwtValidationService jwt,CurrentAccountClient accounts,RequestMatcher publicPaths){this.jwt=jwt;this.accounts=accounts;this.publicPaths=publicPaths;}
    @Override protected boolean shouldNotFilter(HttpServletRequest r){return publicPaths.matches(r);}
    @Override protected void doFilterInternal(HttpServletRequest r,HttpServletResponse response,FilterChain chain)throws IOException,ServletException{
        var headers=Collections.list(r.getHeaders(HttpHeaders.AUTHORIZATION));
        if(headers.size()!=1||!headers.get(0).regionMatches(true,0,"Bearer ",0,7)){error(response,401);return;}
        String token=headers.get(0).substring(7);
        if(token.isBlank()||token.indexOf(',')>=0||token.chars().anyMatch(Character::isWhitespace)){error(response,401);return;}
        try{
            Claims claims=jwt.validateToken(token);
            if(!Set.of("CUSTOMER","SELLER","ADMIN").contains(claims.get("role",String.class)))throw new JwtException("Invalid role");
            // Use current verified account role, not the JWT's potentially stale role.
            var account=accounts.verify(token,claims.getSubject());
            var context=SecurityContextHolder.createEmptyContext();
            context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(new CustomerPrincipal(account.id(),token,account.role()),null,List.of(new SimpleGrantedAuthority("ROLE_"+account.role()))));
            SecurityContextHolder.setContext(context);
        }catch(JwtException|IllegalArgumentException e){error(response,401);return;}
         catch(PaymentException e){error(response,e.status());return;}
        chain.doFilter(r,response);
    }
    public static void error(HttpServletResponse response,int status)throws IOException{
        SecurityContextHolder.clearContext();response.setStatus(status);response.setContentType("application/json");response.setCharacterEncoding("UTF-8");
        if(status==401)response.setHeader("WWW-Authenticate","Bearer");
        String message=status==401?"Invalid or expired access token":status==403?"Access denied":"User Service unavailable";
        response.getWriter().write(String.format("""
          {"status":%d,"message":"%s"}
          """,status,message));
    }
}
