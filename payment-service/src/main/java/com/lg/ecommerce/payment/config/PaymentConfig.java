package com.lg.ecommerce.payment.config;
import java.time.Clock;
import org.springframework.context.annotation.*;
import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
@Configuration
public class PaymentConfig {
 @Bean Clock paymentClock(){return Clock.systemUTC();}
 @Bean OpenAPI paymentOpenApi(){return new OpenAPI().info(new Info().title("LG Payment Service — Test Mode").version("1.0")).components(new Components().addSecuritySchemes("bearerAuth",new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));}
}
