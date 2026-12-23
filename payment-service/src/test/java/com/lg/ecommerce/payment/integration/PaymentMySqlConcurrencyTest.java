package com.lg.ecommerce.payment.integration;
import com.lg.ecommerce.payment.PaymentServiceApplication;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
import org.springframework.beans.factory.annotation.Autowired;
import javax.sql.DataSource;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest(classes=PaymentServiceApplication.class) @ActiveProfiles("test") @EnabledIfEnvironmentVariable(named="PAYMENT_MYSQL_TEST",matches="true")
class PaymentMySqlConcurrencyTest extends AbstractPaymentCases{
 static final String SCHEMA="lg_ecommerce_payment_sprint8_test",URL="jdbc:mysql://localhost:3306/"+SCHEMA+"?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
 @Autowired DataSource datasource;
 @DynamicPropertySource static void db(DynamicPropertyRegistry r){String url=System.getenv().getOrDefault("PAYMENT_TEST_DB_URL",URL),user=System.getenv("PAYMENT_TEST_DB_USER"),pass=System.getenv("PAYMENT_TEST_DB_PASSWORD");if(!URL.equals(url)||user==null||user.isBlank()||"root".equalsIgnoreCase(user)||pass==null||pass.isBlank())throw new IllegalArgumentException("Dedicated isolated MySQL schema and non-root credentials required");r.add("spring.datasource.url",()->URL);r.add("spring.datasource.username",()->user);r.add("spring.datasource.password",()->pass);r.add("spring.datasource.driver-class-name",()->"com.mysql.cj.jdbc.Driver");r.add("spring.datasource.hikari.connection-init-sql",()->"SET SESSION innodb_lock_wait_timeout=5");r.add("spring.jpa.database-platform",()->"org.hibernate.dialect.MySQLDialect");}
 @Override @BeforeEach void reset(){try(var c=datasource.getConnection()){assertEquals(SCHEMA,c.getCatalog());}catch(java.sql.SQLException e){throw new IllegalStateException(e);}super.reset();}
}
