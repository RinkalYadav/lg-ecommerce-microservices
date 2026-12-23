package com.lg.ecommerce.order.integration;
import com.lg.ecommerce.order.OrderServiceApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import javax.sql.DataSource;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest(classes={OrderServiceApplication.class,OrderTestSupport.TimeConfig.class})
@ActiveProfiles("test") @EnabledIfEnvironmentVariable(named="ORDER_MYSQL_TEST",matches="true")
class OrderMySqlConcurrencyTest extends AbstractOrderConcurrencyCases{
 private static final String SCHEMA="lg_ecommerce_order_sprint7_test";
 private static final String URL="jdbc:mysql://localhost:3306/"+SCHEMA+"?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
 @Autowired DataSource dataSource;
 @DynamicPropertySource static void db(DynamicPropertyRegistry r){
  String url=System.getenv().getOrDefault("ORDER_TEST_DB_URL",URL),user=System.getenv("ORDER_TEST_DB_USER"),pass=System.getenv("ORDER_TEST_DB_PASSWORD");
  if(!URL.equals(url)||user==null||user.isBlank()||"root".equalsIgnoreCase(user)||pass==null||pass.isBlank())throw new IllegalArgumentException("Dedicated isolated MySQL schema and non-root credentials required");
  r.add("spring.datasource.url",()->URL);r.add("spring.datasource.username",()->user);r.add("spring.datasource.password",()->pass);
  r.add("spring.datasource.driver-class-name",()->"com.mysql.cj.jdbc.Driver");r.add("spring.datasource.hikari.connection-init-sql",()->"SET SESSION innodb_lock_wait_timeout=5");
  r.add("spring.jpa.database-platform",()->"org.hibernate.dialect.MySQLDialect");r.add("spring.jpa.hibernate.ddl-auto",()->"create-drop");
 }
 @Override @BeforeEach protected void reset(){try(var c=dataSource.getConnection()){assertEquals(SCHEMA,c.getCatalog());}catch(java.sql.SQLException e){throw new IllegalStateException(e);}super.reset();}
}
