package com.lg.ecommerce.order.integration;
import com.lg.ecommerce.order.OrderServiceApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
@SpringBootTest(classes={OrderServiceApplication.class,OrderTestSupport.TimeConfig.class})
@ActiveProfiles("test")
class OrderConcurrencyTest extends AbstractOrderConcurrencyCases {
 @DynamicPropertySource static void db(DynamicPropertyRegistry r){h2(r,"order_concurrency_test");}
}
