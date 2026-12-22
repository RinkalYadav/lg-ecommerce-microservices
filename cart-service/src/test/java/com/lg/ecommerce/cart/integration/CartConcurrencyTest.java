package com.lg.ecommerce.cart.integration;

import com.lg.ecommerce.cart.CartServiceApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
@SpringBootTest(classes=CartServiceApplication.class)
@ActiveProfiles("test")
class CartConcurrencyTest extends AbstractCartConcurrencyCases{
    @DynamicPropertySource static void db(DynamicPropertyRegistry r){isolatedH2(r,"cart_concurrency_test");}
}
