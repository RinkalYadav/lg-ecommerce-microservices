package com.lg.ecommerce.payment.controller;
import com.lg.ecommerce.payment.security.Customers;
import com.lg.ecommerce.payment.service.PaymentService;
import com.lg.ecommerce.payment.enums.PaymentStatus;
import com.lg.ecommerce.payment.exception.PaymentException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
@RestController @RequestMapping("/api/payments")
@io.swagger.v3.oas.annotations.tags.Tag(name="Payments")
@io.swagger.v3.oas.annotations.security.SecurityRequirement(name="bearerAuth")
public class PaymentController{
 private final PaymentService service;
 public PaymentController(PaymentService s){service=s;}
 public record Initiate(@NotBlank @Size(max=64)String orderNumber){}
 public record Verify(@NotBlank @Size(max=100)String razorpayOrderId,@NotBlank @Size(max=100)String razorpayPaymentId,@NotBlank @Pattern(regexp="[a-fA-F0-9]{64}")String razorpaySignature){}
 public record Refund(@NotNull @Positive @Digits(integer=16,fraction=2)BigDecimal amount,@NotBlank @Size(max=40)String reasonCode){}
 private String key(HttpServletRequest r){var values=Collections.list(r.getHeaders("Idempotency-Key"));if(values.size()!=1)throw PaymentException.bad("Exactly one Idempotency-Key required");return values.get(0);}
 @PostMapping("/initiate") public ResponseEntity<?> initiate(HttpServletRequest r,@Valid @RequestBody Initiate body){return service.initiate(Customers.current().id(),key(r),body.orderNumber());}
 @PostMapping("/{number}/verify") public ResponseEntity<?> verify(@PathVariable String number,@Valid @RequestBody Verify body){return service.verify(Customers.current().id(),number,body.razorpayOrderId(),body.razorpayPaymentId(),body.razorpaySignature());}
 @GetMapping("/{number}") public PaymentService.Reply get(@PathVariable String number){return service.get(Customers.current().id(),number);}
 @GetMapping public Map<String,Object> list(HttpServletRequest r,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="10")int size,@RequestParam(required=false)PaymentStatus status,@RequestParam(required=false)String orderNumber,@RequestParam(required=false)Instant from,@RequestParam(required=false)Instant to,@RequestParam(defaultValue="createdAt,desc")String sort){
  for(var entry:r.getParameterMap().entrySet())if(!Set.of("page","size","status","orderNumber","from","to","sort").contains(entry.getKey())||entry.getValue().length!=1)throw PaymentException.bad("Unsupported or repeated query parameter");
  return service.list(Customers.current().id(),page,size,status,orderNumber,from,to,sort);
 }
 @PostMapping("/{number}/refunds") public ResponseEntity<?> refund(HttpServletRequest r,@PathVariable String number,@Valid @RequestBody Refund body){return service.refund(Customers.current().id(),number,key(r),body.amount(),body.reasonCode());}
 @GetMapping("/{number}/refunds") public List<PaymentService.RefundReply> refunds(@PathVariable String number){var actor=Customers.current();return service.refunds(number,actor.id(),"ADMIN".equals(actor.role()));}
 @GetMapping("/{number}/refunds/{refund}") public PaymentService.RefundReply refund(@PathVariable String number,@PathVariable String refund){var actor=Customers.current();return service.refund(number,refund,actor.id(),"ADMIN".equals(actor.role()));}
 @GetMapping("/test") public Map<String,String> test(){return Map.of("message","Payment Service authenticated");}
}
