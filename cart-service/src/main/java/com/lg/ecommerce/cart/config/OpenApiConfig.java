package com.lg.ecommerce.cart.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.*;
@Configuration
public class OpenApiConfig{
    @Bean OpenAPI cartOpenApi(){return new OpenAPI().info(new Info().title("LG Cart Service").version("1.0").description("Customer-owned carts. Idempotency-Key for add/update. Availability is advisory; no reservation or checkout."))
       .components(new Components().addSecuritySchemes("bearerAuth",new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));}
}
