package com.lg.ecommerce.user.security;

import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import org.springframework.security.access.AccessDeniedException;

import static org.junit.jupiter.api.Assertions.*;

class RestAccessDeniedHandlerTest {

    @Test
    void shouldReturnJsonForbiddenResponse()
            throws Exception {

        RestAccessDeniedHandler handler =
                new RestAccessDeniedHandler();

        MockHttpServletRequest request =
                new MockHttpServletRequest();

        MockHttpServletResponse response =
                new MockHttpServletResponse();

        handler.handle(
                request,
                response,
                new AccessDeniedException("Access denied")
        );

        assertEquals(
                403,
                response.getStatus()
        );

        assertTrue(
                response.getContentType()
                        .startsWith("application/json")
        );

        assertEquals(
                "{\"message\":\"Access denied\"}",
                response.getContentAsString()
        );
    }
}