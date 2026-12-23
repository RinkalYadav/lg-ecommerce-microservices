package com.lg.ecommerce.order.config;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.*;
@Configuration
public class OpenApiConfig {
    @Bean OpenAPI orderOpenApi(){return new OpenAPI().info(new Info().title("LG Order Service").version("1.0")
       .description("Checkout reserves stock pending payment. Idempotency-Key required; cancellation releases holds. 202 means durable processing, not payment success. No payment endpoint."))
       .components(new Components().addSecuritySchemes("bearerAuth",new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));}
}
