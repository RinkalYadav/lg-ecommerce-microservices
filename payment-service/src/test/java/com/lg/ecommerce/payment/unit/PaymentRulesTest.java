package com.lg.ecommerce.payment.unit;
import com.lg.ecommerce.payment.service.PaymentRules;
import com.lg.ecommerce.payment.provider.RazorpayPaymentGateway;
import com.lg.ecommerce.payment.exception.PaymentException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class PaymentRulesTest{
 @Test void money(){assertEquals(12345,PaymentRules.minor(new BigDecimal("123.45"),"INR"));assertEquals(new BigDecimal("123.45"),PaymentRules.major(12345));for(String a:new String[]{"0","-1","1.001","99999999999999999999"})assertThrows(PaymentException.class,()->PaymentRules.minor(new BigDecimal(a),"INR"));assertThrows(PaymentException.class,()->PaymentRules.minor(BigDecimal.ONE,"USD"));}
 @Test void signatures()throws Exception{byte[] body="order_test|pay_test".getBytes(StandardCharsets.UTF_8);Mac m=Mac.getInstance("HmacSHA256");m.init(new SecretKeySpec("test-key".getBytes(StandardCharsets.UTF_8),"HmacSHA256"));String sig=HexFormat.of().formatHex(m.doFinal(body));assertTrue(RazorpayPaymentGateway.verify(body,sig,"test-key"));assertFalse(RazorpayPaymentGateway.verify("modified".getBytes(StandardCharsets.UTF_8),sig,"test-key"));assertFalse(RazorpayPaymentGateway.verify(body,sig,"wrong"));assertFalse(RazorpayPaymentGateway.verify(body,"abc","test-key"));}
 @Test void keys(){assertEquals(64,PaymentRules.key("operation-1").length());assertThrows(PaymentException.class,()->PaymentRules.key("spaces not allowed"));assertThrows(PaymentException.class,()->PaymentRules.key(null));assertDoesNotThrow(()->PaymentRules.payment(PaymentRules.number("PAY")));}
 @Test void liveCredentialsForbidden(){assertThrows(IllegalArgumentException.class,()->new RazorpayPaymentGateway(true,true,"rzp_live_x","secret","webhook",100,100));assertThrows(IllegalArgumentException.class,()->new RazorpayPaymentGateway(true,true,"rzp_test_x","","webhook",100,100));}
}
