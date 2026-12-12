package com.lg.ecommerce.user.security;

import jakarta.servlet.FilterChain;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtAuthenticationFilterTest {

    @AfterEach
    void clearContext() {

        SecurityContextHolder.clearContext();
    }

    @Test
    void shouldPopulateAuthenticatedSecurityContext()
            throws Exception {

        JwtService jwtService = new JwtService(
                "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
                900000,
                "lg-ecommerce-user-service"
        );

        CustomUserDetailsService userDetailsService =
                mock(CustomUserDetailsService.class);

        RestAuthenticationEntryPoint entryPoint =
                new RestAuthenticationEntryPoint();

        JwtAuthenticationFilter filter =
                new JwtAuthenticationFilter(
                        jwtService,
                        userDetailsService,
                        entryPoint
                );

        when(
                userDetailsService.loadUserByUsername(
                        "rahul@example.com"
                )
        ).thenReturn(
                User.withUsername("rahul@example.com")
                        .password("unused-test-password")
                        .roles("CUSTOMER")
                        .build()
        );

        String token = jwtService.generateToken(
                "rahul@example.com",
                "CUSTOMER"
        );

        MockHttpServletRequest request =
                new MockHttpServletRequest(
                        "GET",
                        "/api/users/test"
                );

        request.setServletPath("/api/users/test");

        request.addHeader(
                "Authorization",
                "Bearer " + token
        );

        MockHttpServletResponse response =
                new MockHttpServletResponse();

        FilterChain chain = (req, res) -> {

            Authentication authentication =
                    SecurityContextHolder.getContext()
                            .getAuthentication();

            assertNotNull(authentication);

            assertTrue(authentication.isAuthenticated());

            assertEquals(
                    "rahul@example.com",
                    authentication.getName()
            );

            assertNull(authentication.getCredentials());

            assertTrue(
                    authentication.getAuthorities()
                            .stream()
                            .anyMatch(authority ->
                                    authority.getAuthority()
                                            .equals("ROLE_CUSTOMER")
                            )
            );
        };

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());

        verify(userDetailsService)
                .loadUserByUsername("rahul@example.com");
    }
}