package com.lg.ecommerce.order.config;
import java.time.Clock;
import org.springframework.context.annotation.*;
@Configuration
public class OrderConfig {
    @Bean Clock orderClock(){return Clock.systemUTC();}
}
