package com.lg.ecommerce.payment.integration;
import com.lg.ecommerce.payment.PaymentServiceApplication;
import com.lg.ecommerce.payment.provider.PaymentGateway;
import com.lg.ecommerce.payment.provider.PaymentGateway.*;
import com.lg.ecommerce.payment.client.OrderClient;
import com.lg.ecommerce.payment.service.*;
import com.lg.ecommerce.payment.enums.*;
import com.lg.ecommerce.payment.exception.PaymentException;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.beans.factory.annotation.Autowired;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
@SpringBootTest(classes=PaymentServiceApplication.class,properties="spring.datasource.url=jdbc:h2:mem:payment_recovery;MODE=MySQL;DB_CLOSE_DELAY=-1") @ActiveProfiles("test")
class PaymentRecoveryTest{
 @Autowired PaymentTx tx;@Autowired PaymentWorker worker;
 @MockitoBean PaymentGateway provider;@MockitoBean OrderClient order;
 @Test void lostCreateResponseReconciledWithoutSecondPost(){
  String n="LG-20261223-"+UUID.randomUUID().toString().toUpperCase(Locale.ROOT);
  var c=new OrderClient.Context(n,1,new java.math.BigDecimal("100.00"),"INR","PENDING_PAYMENT","NOT_STARTED",java.time.Instant.now().plusSeconds(900),null,true,null);
  when(provider.enabled()).thenReturn(true);when(provider.keyId()).thenReturn("rzp_test_mock");when(order.context(n)).thenReturn(c);
  long id=tx.initiate(1,"key","fp",c);String receipt=tx.read(id).paymentNumber();
  when(provider.createOrder(10000,"INR",receipt)).thenThrow(PaymentException.unavailable("lost response"));
  worker.drive(id);assertEquals(PaymentStatus.RECOVERY_REQUIRED,tx.read(id).status());
  var ref=new OrderRef("order_recovered",receipt,10000,"INR","created");
  when(provider.findOrder(receipt)).thenReturn(Optional.of(ref));when(provider.fetchOrder(ref.id())).thenReturn(ref);when(provider.payments(ref.id())).thenReturn(List.of());
  tx.wake(id);worker.drive(id);assertEquals(ref.id(),tx.read(id).providerOrderId());verify(provider,times(1)).createOrder(10000,"INR",receipt);
  when(provider.payments(ref.id())).thenReturn(List.of(new PaymentRef("pay_recovered",ref.id(),10000,"INR","captured",true,0)));
  when(provider.fetchPayment("pay_recovered")).thenReturn(new PaymentRef("pay_recovered",ref.id(),10000,"INR","captured",true,0));
  when(order.capture(eq(n),eq(receipt),eq(1L),any(),eq("INR"))).thenReturn("COMPLETED");
  tx.wake(id);worker.drive(id);assertEquals(SettlementStatus.COMPLETED,tx.read(id).settlementStatus());
 }
}
