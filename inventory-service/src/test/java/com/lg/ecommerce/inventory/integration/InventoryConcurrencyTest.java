package com.lg.ecommerce.inventory.integration;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
@SpringBootTest(classes={com.lg.ecommerce.inventory.InventoryServiceApplication.class,InventoryTestSupport.TimeConfig.class})
@ActiveProfiles("test")

class InventoryConcurrencyTest extends AbstractConcurrencyCases{
    @org.springframework.test.context.DynamicPropertySource
    static void isolatedH2(org.springframework.test.context.DynamicPropertyRegistry r){
        r.add("spring.datasource.url",()->"jdbc:h2:mem:lg_inventory_h2_concurrency_test;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=5000");
        r.add("spring.datasource.driver-class-name",()->"org.h2.Driver");
        r.add("spring.datasource.username",()->"sa"); r.add("spring.datasource.password",()->"");
        r.add("spring.datasource.hikari.connection-init-sql",()->"SELECT 1");
        r.add("spring.jpa.database-platform",()->"org.hibernate.dialect.H2Dialect");
        r.add("spring.jpa.hibernate.ddl-auto",()->"create-drop");
    }
}
