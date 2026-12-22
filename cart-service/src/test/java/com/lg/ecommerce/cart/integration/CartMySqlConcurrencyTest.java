package com.lg.ecommerce.cart.integration;

import com.lg.ecommerce.cart.CartServiceApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import javax.sql.DataSource;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest(classes=CartServiceApplication.class)
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named="CART_MYSQL_TEST",matches="true")
class CartMySqlConcurrencyTest extends AbstractCartConcurrencyCases {
    private static final String SCHEMA="lg_ecommerce_cart_sprint6_test";
    private static final String URL="jdbc:mysql://localhost:3306/"+SCHEMA+"?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    @Autowired DataSource dataSource;
    @DynamicPropertySource static void db(DynamicPropertyRegistry r){
        // Guard BEFORE Spring can execute create-drop. Only this local dedicated schema is accepted.
        String url=System.getenv().getOrDefault("CART_TEST_DB_URL",URL);
        if(!URL.equals(url))throw new IllegalArgumentException("CART_TEST_DB_URL must equal the documented isolated test URL");
        String user=System.getenv("CART_TEST_DB_USER"),password=System.getenv("CART_TEST_DB_PASSWORD");
        if(user==null||user.isBlank()||"root".equalsIgnoreCase(user)||password==null||password.isBlank())throw new IllegalArgumentException("Dedicated test credentials required");
        r.add("spring.datasource.url",()->URL);r.add("spring.datasource.username",()->user);r.add("spring.datasource.password",()->password);
        r.add("spring.datasource.driver-class-name",()->"com.mysql.cj.jdbc.Driver");
        r.add("spring.datasource.hikari.connection-init-sql",()->"SET SESSION innodb_lock_wait_timeout=5");
        r.add("spring.jpa.database-platform",()->"org.hibernate.dialect.MySQLDialect");r.add("spring.jpa.hibernate.ddl-auto",()->"create-drop");
    }
    @Override @BeforeEach void reset(){
        try(var c=dataSource.getConnection()){assertEquals(SCHEMA,c.getCatalog(),"Refusing test cleanup outside dedicated schema");}
        catch(java.sql.SQLException ex){throw new IllegalStateException(ex);}
        super.reset();
    }
}
