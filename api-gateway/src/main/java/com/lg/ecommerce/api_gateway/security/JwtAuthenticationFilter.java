package com.lg.ecommerce.api_gateway.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtValidationService jwtValidationService;
    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RequestMatcher publicEndpoints;

    public JwtAuthenticationFilter(
            JwtValidationService jwtValidationService,
            RestAuthenticationEntryPoint authenticationEntryPoint,
            RequestMatcher publicEndpoints) {

        this.jwtValidationService = jwtValidationService;
        this.authenticationEntryPoint = authenticationEntryPoint;
        this.publicEndpoints = publicEndpoints;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return publicEndpoints.matches(request);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        List<String> authorizationHeaders = Collections.list(
                request.getHeaders(HttpHeaders.AUTHORIZATION));

        if (authorizationHeaders.size() != 1) {
            rejectRequest(request, response);
            return;
        }

        String header = authorizationHeaders.get(0);

        if (!header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            rejectRequest(request, response);
            return;
        }

        String token = header.substring(7);

        if (token.isBlank() || token.indexOf(',') >= 0
                || token.chars().anyMatch(Character::isWhitespace)) {
            rejectRequest(request, response);
            return;
        }

        Claims claims;

        try {
            claims = jwtValidationService.validateToken(token);
        } catch (JwtException | IllegalArgumentException exception) {
            rejectRequest(request, response);
            return;
        }

        // Authentication only. User Service owns account status and roles.
        UsernamePasswordAuthenticationToken authentication =
                UsernamePasswordAuthenticationToken.authenticated(
                        claims.getSubject(), null, List.of());

        SecurityContext context =
                SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);

        // Keep this outside the JWT exception handler so downstream
        // failures never become gateway authentication failures.
        filterChain.doFilter(request, response);
    }

    private void rejectRequest(
            HttpServletRequest request,
            HttpServletResponse response)
            throws IOException, ServletException {

        SecurityContextHolder.clearContext();
        authenticationEntryPoint.commence(
                request, response,
                new BadCredentialsException(
                        "Invalid or expired access token"));
    }
}
