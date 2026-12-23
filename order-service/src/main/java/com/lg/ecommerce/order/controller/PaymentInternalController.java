package com.lg.ecommerce.order.controller;
import com.lg.ecommerce.order.orchestration.*;
import com.lg.ecommerce.order.service.OrderKeys;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/orders/internal")
public class PaymentInternalController {
 private final OrderTransactions tx;private final OrderWorker worker;private final CartCleanupWorker cleanup;
 public PaymentInternalController(OrderTransactions tx,OrderWorker worker,CartCleanupWorker cleanup){this.tx=tx;this.worker=worker;this.cleanup=cleanup;}
 public record Capture(@NotBlank @Pattern(regexp="PAY-[A-F0-9]{32}") String paymentNumber,@NotNull @Positive Long customerId,@NotNull @Positive @Digits(integer=16,fraction=2) BigDecimal amount,@NotBlank @Pattern(regexp="INR")String currency){}
 public record Refund(@NotBlank @Pattern(regexp="PAY-[A-F0-9]{32}")String paymentNumber,@NotNull @Positive Long customerId,@NotNull @Positive @Digits(integer=16,fraction=2)BigDecimal total,@NotBlank @Pattern(regexp="INR")String currency){}
 @GetMapping("/{number}/context") public OrderTransactions.PaymentContext context(@PathVariable String number){OrderKeys.checkNumber(number);return tx.paymentContext(number);}
 @PostMapping("/{number}/capture") public Map<String,String> capture(@PathVariable String number,@Valid @RequestBody Capture r){
  OrderKeys.checkNumber(number);var accepted=tx.acceptCapture(number,r.paymentNumber(),r.customerId(),r.amount(),r.currency());
  if("REFUND_REQUIRED".equals(accepted.result()))return Map.of("result","REFUND_REQUIRED");
  if(!"COMPLETED".equals(accepted.result()))worker.drive(accepted.id());
  var c=tx.paymentContext(number);if(c.status()==com.lg.ecommerce.order.enums.OrderStatus.CONFIRMED){cleanup.run(accepted.id());return Map.of("result","COMPLETED");}
  return Map.of("result","PENDING");
 }
 @PostMapping("/{number}/refund") public Map<String,String> refund(@PathVariable String number,@Valid @RequestBody Refund r){OrderKeys.checkNumber(number);return Map.of("result",tx.recordRefund(number,r.paymentNumber(),r.customerId(),r.total(),r.currency()));}
 // Only normal deadline-based expiry, never a generic client-supplied failure/status mutation.
 @PostMapping("/{number}/expire") public Map<String,String> expire(@PathVariable String number){OrderKeys.checkNumber(number);var c=tx.expirePayment(number);if("PENDING".equals(c.result()))worker.drive(c.id());return Map.of("result",tx.paymentContext(number).status().name());}
}
