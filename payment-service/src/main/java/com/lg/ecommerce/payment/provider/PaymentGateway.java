package com.lg.ecommerce.payment.provider;
import java.util.*;
public interface PaymentGateway{
 record OrderRef(String id,String receipt,long amount,String currency,String status){}
 record PaymentRef(String id,String orderId,long amount,String currency,String status,boolean captured,long refunded){}
 record RefundRef(String id,String paymentId,String receipt,long amount,String status){}
 boolean enabled();
 String keyId();
 OrderRef createOrder(long amount,String currency,String receipt);
 Optional<OrderRef> findOrder(String receipt);
 OrderRef fetchOrder(String id);
 List<PaymentRef> payments(String orderId);
 PaymentRef fetchPayment(String id);
 RefundRef createRefund(String paymentId,long amount,String receipt);
 Optional<RefundRef> findRefund(String paymentId,String receipt);
 RefundRef fetchRefund(String paymentId,String refundId);
 boolean verifyCheckout(String storedOrderId,String paymentId,String signature);
 boolean verifyWebhook(byte[] body,String signature);
}
