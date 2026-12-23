package com.lg.ecommerce.order.orchestration;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;
/**
 * Reserved for a future verified payment adapter. No HTTP mapping, simulated payment, or production
 * observer invokes this package-private boundary in Sprint 7. Tests exercise it with controlled stock.
 */
@Component
public class PaymentConfirmationBoundary {
 private final OrderTransactions tx;private final OrderWorker worker;
 public PaymentConfirmationBoundary(OrderTransactions tx,OrderWorker worker){this.tx=tx;this.worker=worker;}
 void afterVerifiedPayment(String orderNumber,BigDecimal verifiedAmount,String verifiedCurrency){
  worker.drive(tx.beginConfirmation(orderNumber,verifiedAmount,verifiedCurrency));
 }
}
