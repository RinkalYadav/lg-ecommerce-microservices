package com.lg.ecommerce.order.controller;
import com.lg.ecommerce.order.dto.*;
import com.lg.ecommerce.order.enums.OrderStatus;
import com.lg.ecommerce.order.exception.OrderException;
import com.lg.ecommerce.order.security.Customers;
import com.lg.ecommerce.order.service.OrderService;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
@RestController @RequestMapping("/api/orders")
@SecurityRequirement(name="bearerAuth")
public class OrderController {
 private final OrderService service;
 public OrderController(OrderService service){this.service=service;}
 private static void query(HttpServletRequest r,String... allowed){
  var keys=Set.of(allowed);for(var e:r.getParameterMap().entrySet())if(!keys.contains(e.getKey())||e.getValue().length!=1)throw OrderException.bad("Unsupported or repeated query parameter");
 }
 private static ResponseEntity<String> response(OperationReply reply){return ResponseEntity.status(reply.status()).contentType(MediaType.APPLICATION_JSON).body(reply.json());}
 @GetMapping("/test") public Map<String,String> test(HttpServletRequest http){query(http);return Map.of("message","Order Service is running");}
 @PostMapping("/checkout") @Operation(summary="Reserve stock for current cart; no payment. 201 reserved, 202 processing, 409 conflict.")
 public ResponseEntity<String> checkout(@RequestHeader("Idempotency-Key")String key,@Valid @RequestBody CheckoutRequest request,HttpServletRequest http){
  query(http);if(java.util.Collections.list(http.getHeaders("Idempotency-Key")).size()!=1)throw OrderException.bad("Exactly one Idempotency-Key required");return response(service.checkout(Customers.current(),request,key));
 }
 @PostMapping("/{orderNumber}/cancel") @Operation(summary="Idempotent by order number; 200 released, 202 processing")
 public ResponseEntity<String> cancel(@PathVariable String orderNumber,@RequestBody(required=false) byte[] body,HttpServletRequest http){query(http);if(body!=null&&body.length>0)throw OrderException.bad("Cancellation request must have no body");return response(service.cancel(Customers.current(),orderNumber));}
 @GetMapping("/{orderNumber}") public OrderDetails get(@PathVariable String orderNumber,HttpServletRequest http){query(http);return service.details(Customers.current().id(),orderNumber);}
 @GetMapping("/{orderNumber}/history") public List<HistoryEntry> history(@PathVariable String orderNumber,HttpServletRequest http){query(http);return service.history(Customers.current().id(),orderNumber);}
 @GetMapping public OrderPage list(@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="10")int size,@RequestParam(required=false)OrderStatus status,
 @RequestParam(required=false)Instant from,@RequestParam(required=false)Instant to,@RequestParam(required=false)String orderNumber,
 @RequestParam(defaultValue="createdAt,desc")String sort,HttpServletRequest http){
  query(http,"page","size","status","from","to","orderNumber","sort");return service.list(Customers.current().id(),page,size,status,from,to,orderNumber,sort);
 }
}
