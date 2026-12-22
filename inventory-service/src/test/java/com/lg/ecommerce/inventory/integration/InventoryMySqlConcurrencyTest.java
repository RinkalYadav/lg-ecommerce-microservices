package com.lg.ecommerce.inventory.integration;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
@SpringBootTest(classes={com.lg.ecommerce.inventory.InventoryServiceApplication.class,InventoryTestSupport.TimeConfig.class},properties={
    "spring.datasource.url=jdbc:mysql://localhost:3306/lg_ecommerce_inventory_sprint5_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC",
    "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
    "spring.datasource.username=${INVENTORY_TEST_DB_USER}",
    "spring.datasource.password=${INVENTORY_TEST_DB_PASSWORD}",
    "spring.datasource.hikari.connection-init-sql=SET SESSION innodb_lock_wait_timeout=5",
    "spring.jpa.database-platform=org.hibernate.dialect.MySQLDialect",
    "spring.jpa.hibernate.ddl-auto=create-drop"
})
@ActiveProfiles("test")

@EnabledIfEnvironmentVariable(named="INVENTORY_MYSQL_TEST",matches="true")
class InventoryMySqlConcurrencyTest extends AbstractConcurrencyCases{
    @DynamicPropertySource static void isolatedDatabase(DynamicPropertyRegistry r){
        // A fixed schema and explicit test credentials; never use DB_PASSWORD or dev DB URL.
        r.add("spring.datasource.url",()->"jdbc:mysql://localhost:3306/lg_ecommerce_inventory_sprint5_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
        r.add("spring.datasource.username",()->System.getenv("INVENTORY_TEST_DB_USER"));
        r.add("spring.datasource.password",()->System.getenv("INVENTORY_TEST_DB_PASSWORD"));
        r.add("spring.datasource.driver-class-name",()->"com.mysql.cj.jdbc.Driver");
        r.add("spring.datasource.hikari.connection-init-sql",()->"SET SESSION innodb_lock_wait_timeout=5");
        r.add("spring.jpa.database-platform",()->"org.hibernate.dialect.MySQLDialect");
        r.add("spring.jpa.hibernate.ddl-auto",()->"create-drop");
    }
}
