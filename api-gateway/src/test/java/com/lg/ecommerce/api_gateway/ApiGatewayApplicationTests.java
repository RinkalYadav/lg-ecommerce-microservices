package com.lg.ecommerce.api_gateway;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import com.lg.ecommerce.api_gateway.security.JwtTestTokens;

@SpringBootTest
@ActiveProfiles("test")
class ApiGatewayApplicationTests {

    @DynamicPropertySource
    static void testKey(DynamicPropertyRegistry registry) {
        registry.add("jwt.secret", () -> JwtTestTokens.SECRET);
        registry.add("jwt.issuer", () -> JwtTestTokens.ISSUER);
    }

	@Test
	void contextLoads() {
	}

}
