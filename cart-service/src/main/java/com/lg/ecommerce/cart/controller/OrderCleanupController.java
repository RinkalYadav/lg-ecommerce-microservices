package com.lg.ecommerce.cart.controller;
import com.lg.ecommerce.cart.service.*;
import com.lg.ecommerce.cart.service.impl.CartTransactions;
import com.lg.ecommerce.cart.enums.OperationType;
import com.lg.ecommerce.cart.exception.CartException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import org.springframework.dao.DataIntegrityViolationException;
@RestController @RequestMapping("/api/cart/internal")
public class OrderCleanupController{
 private final CartTransactions tx;
 public OrderCleanupController(CartTransactions tx){this.tx=tx;}
 public record Cleanup(@NotNull @Positive Long customerId,@NotNull @Positive Long cartId,@NotNull @PositiveOrZero Long cartVersion,@NotBlank @Size(max=64) String orderNumber){}
 @PostMapping("/cleanup") public ResponseEntity<String> clean(@Valid @RequestBody Cleanup r,@RequestHeader("Idempotency-Key")String k){
  var key=OperationKey.of(r.customerId(),OperationType.ORDER_CLEANUP,k,r.orderNumber()+":"+r.cartId()+":"+r.cartVersion());
  OperationReply reply;
  try{reply=tx.cleanupPaidOrder(key,r.cartId(),r.cartVersion());}catch(DataIntegrityViolationException e){reply=tx.replay(key).orElseThrow(()->CartException.conflict("Cleanup conflict; retry"));}
  return ResponseEntity.status(reply.status()).contentType(MediaType.APPLICATION_JSON).body(reply.json());
 }
}
