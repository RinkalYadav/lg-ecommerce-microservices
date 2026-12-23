package com.lg.ecommerce.order.orchestration;
import com.lg.ecommerce.order.OrderServiceApplication;
import com.lg.ecommerce.order.integration.OrderTestSupport;
import com.lg.ecommerce.order.enums.OrderStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest(classes={OrderServiceApplication.class,OrderTestSupport.TimeConfig.class}) @ActiveProfiles("test")
class PaymentBoundaryTest extends OrderTestSupport {
 @DynamicPropertySource static void db(DynamicPropertyRegistry r){h2(r,"order_payment_fixture");}
 @Autowired PaymentConfirmationBoundary boundary;
 @Test void trustedTestFixtureOnlyConfirmsAfterExpectedAmount(){
  var r=checkout("paid");String number=number(r);assertEquals(OrderStatus.PENDING_PAYMENT,state(number));
  assertThrows(com.lg.ecommerce.order.exception.OrderException.class,()->boundary.afterVerifiedPayment(number,BigDecimal.ONE,"INR"));
  boundary.afterVerifiedPayment(number,request().expectedTotalAmount(),"INR");assertEquals(OrderStatus.CONFIRMED,state(number));
  assertEquals(0,held());assertThrows(com.lg.ecommerce.order.exception.OrderException.class,()->service.cancel(customer,number));
 }
}
