package com.lg.ecommerce.product.security;

import com.lg.ecommerce.product.client.CurrentAccountClient;
import com.lg.ecommerce.product.exception.*;
import io.jsonwebtoken.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.*;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.Collections;
import java.util.List;

public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtValidationService jwt;
    private final CurrentAccountClient accounts;
    private final RestAuthenticationEntryPoint entryPoint;
    private final RequestMatcher publicEndpoints;

    public JwtAuthenticationFilter(JwtValidationService jwt, CurrentAccountClient accounts,
                                   RestAuthenticationEntryPoint entryPoint, RequestMatcher publicEndpoints) {
        this.jwt = jwt;
        this.accounts = accounts;
        this.entryPoint = entryPoint;
        this.publicEndpoints = publicEndpoints;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // Catalog endpoints are deliberately anonymous even when a stale token
        // is sent (same public endpoint convention as LG-118).
        return publicEndpoints.matches(request) || InventoryMetadataAuthentication.PATH.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        List<String> headers = Collections.list(request.getHeaders(HttpHeaders.AUTHORIZATION));
        if (headers.size() != 1 || !headers.get(0).regionMatches(true, 0, "Bearer ", 0, 7)) {
            reject(request, response);
            return;
        }
        String token = headers.get(0).substring(7);
        if (token.isBlank() || token.indexOf(',') >= 0 || token.chars().anyMatch(Character::isWhitespace)) {
            reject(request, response);
            return;
        }
        try {
            Claims claims = jwt.validateToken(token);
            if (!List.of("CUSTOMER", "SELLER", "ADMIN").contains(claims.get("role", String.class))) {
                reject(request, response);
                return;
            }
            CurrentAccount current = accounts.verify(token, claims.getSubject());
            var authentication = UsernamePasswordAuthenticationToken.authenticated(
                    current, null, List.of(new SimpleGrantedAuthority("ROLE_" + current.role())));
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
        } catch (JwtException | IllegalArgumentException | AccountInvalidException ex) {
            reject(request, response);
            return;
        } catch (AccountUnavailableException ex) {
            SecurityContextHolder.clearContext();
            response.setStatus(503);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("""
                    {"status":503,"message":"User Service unavailable"}
                    """);
            return;
        }
        chain.doFilter(request, response);
    }

    private void reject(HttpServletRequest req, HttpServletResponse res) throws IOException {
        SecurityContextHolder.clearContext();
        entryPoint.commence(req, res, new BadCredentialsException("Invalid or expired access token"));
    }
}
