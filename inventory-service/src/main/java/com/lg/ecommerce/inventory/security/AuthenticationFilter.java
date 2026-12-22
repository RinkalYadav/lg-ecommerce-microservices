package com.lg.ecommerce.inventory.security;

import com.lg.ecommerce.inventory.client.CurrentAccountClient;
import com.lg.ecommerce.inventory.exception.InventoryException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import io.jsonwebtoken.*;

public class AuthenticationFilter extends OncePerRequestFilter {
    private final JwtValidationService jwt;
    private final ServiceTokens services;
    private final CurrentAccountClient accounts;
    private final RequestMatcher publicPaths;
    public AuthenticationFilter(JwtValidationService jwt,ServiceTokens services,CurrentAccountClient accounts,RequestMatcher publicPaths){this.jwt=jwt;this.services=services;this.accounts=accounts;this.publicPaths=publicPaths;}
    @Override protected boolean shouldNotFilter(HttpServletRequest r){return publicPaths.matches(r);}
    @Override protected void doFilterInternal(HttpServletRequest r,HttpServletResponse response,FilterChain chain)throws IOException,ServletException{
        var headers=Collections.list(r.getHeaders(HttpHeaders.AUTHORIZATION));
        if(headers.size()!=1||!headers.get(0).regionMatches(true,0,"Bearer ",0,7)){error(response,401);return;}
        String token=headers.get(0).substring(7);
        if(token.isBlank()||token.indexOf(',')>=0||token.chars().anyMatch(Character::isWhitespace)){error(response,401);return;}
        try{
            ServicePrincipal service=null;
            try{service=services.validate(token);}catch(JwtException|IllegalArgumentException ignored){}
            Object principal; List<SimpleGrantedAuthority> authorities;
            if(service!=null){principal=service;authorities=service.scopes().stream().map(SimpleGrantedAuthority::new).toList();}
            else{
                Claims claims=jwt.validateToken(token);
                if(!Set.of("CUSTOMER","SELLER","ADMIN").contains(claims.get("role",String.class)))throw new JwtException("Invalid role");
                var user=accounts.verify(token,claims.getSubject());principal=user;authorities=List.of(new SimpleGrantedAuthority("ROLE_"+user.role()));
            }
            var context=SecurityContextHolder.createEmptyContext();
            context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal,null,authorities));
            SecurityContextHolder.setContext(context);
        } catch(JwtException|IllegalArgumentException e){error(response,401);return;}
          catch(InventoryException e){error(response,e.status()==503?503:401);return;}
        chain.doFilter(r,response);
    }
    public static void error(HttpServletResponse response,int status)throws IOException{
        SecurityContextHolder.clearContext();response.setStatus(status);response.setContentType("application/json");response.setCharacterEncoding("UTF-8");
        if(status==401)response.setHeader("WWW-Authenticate","Bearer");
        String msg=status==401?"Invalid or expired access token":status==403?"Access denied":"User Service unavailable";
        response.getWriter().write(String.format("""
            {"status":%d,"message":"%s"}
            """,status,msg));
    }
}
