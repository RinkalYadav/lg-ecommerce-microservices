package com.lg.ecommerce.inventory.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.*;
@Configuration
public class OpenApiConfig {
    @Bean OpenAPI inventoryOpenApi(){return new OpenAPI().info(new Info().title("LG Inventory Service").version("1.0").description("Stock management, availability and trusted reservations. Idempotency-Key required for mutations."))
      .components(new Components().addSecuritySchemes("bearerAuth",new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT"))
                                  .addSecuritySchemes("serviceAuth",new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("Service JWT")));}
    @Bean GroupedOpenApi inventoryPublic(){return GroupedOpenApi.builder().group("inventory").pathsToMatch("/api/inventory/**").pathsToExclude("/api/inventory/internal/**").build();}
    @Bean GroupedOpenApi inventoryInternal(){return GroupedOpenApi.builder().group("trusted-reservations").pathsToMatch("/api/inventory/internal/**").build();}
}
