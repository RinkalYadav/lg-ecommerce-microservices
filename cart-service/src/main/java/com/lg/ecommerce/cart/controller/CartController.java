package com.lg.ecommerce.cart.controller;

import com.lg.ecommerce.cart.dto.request.*;
import com.lg.ecommerce.cart.dto.response.*;
import com.lg.ecommerce.cart.security.Customers;
import com.lg.ecommerce.cart.service.*;
import com.lg.ecommerce.cart.exception.CartException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;
@RestController @RequestMapping("/api/cart")
@SecurityRequirement(name="bearerAuth")
public class CartController {
    private final CartService carts;
    public CartController(CartService carts){this.carts=carts;}
    private static void noQuery(HttpServletRequest r){if(!r.getParameterMap().isEmpty())throw CartException.bad("Unsupported query parameter");}
    private static ResponseEntity<String> reply(OperationReply r){return ResponseEntity.status(r.status()).contentType(MediaType.APPLICATION_JSON).body(r.json());}
    static Long version(String value){
        if(value==null)return null;
        String v=value.strip();
        if(v.length()>=2&&v.charAt(0)==34&&v.charAt(v.length()-1)==34)v=v.substring(1,v.length()-1);
        if(!v.matches("[0-9]{1,19}"))throw CartException.bad("If-Match must be a cart version");
        try{return Long.valueOf(v);}catch(NumberFormatException e){throw CartException.bad("Invalid cart version");}
    }
    @GetMapping("/test") @Operation(summary="Authenticated CUSTOMER service verification")
    public Map<String,String> test(HttpServletRequest r){noQuery(r);Customers.current();return Map.of("message","Cart Service is running");}
    @PostMapping("/items")
    @Operation(summary="Add quantity to an owned cart",description="Checks final quantity; requires Idempotency-Key. Stock is not reserved.",responses={
       @ApiResponse(responseCode="201",description="New item",content=@Content(schema=@Schema(implementation=ItemMutationResponse.class))),
       @ApiResponse(responseCode="200",description="Existing item or replay",content=@Content(schema=@Schema(implementation=ItemMutationResponse.class))),
       @ApiResponse(responseCode="409",description="Stock, limit, version or idempotency conflict")})
    public ResponseEntity<String> add(@Valid @RequestBody AddItemRequest body,@RequestHeader("Idempotency-Key")String key,HttpServletRequest r){noQuery(r);return reply(carts.add(Customers.current(),body,key));}
    @PatchMapping("/items/{itemId}")
    @Operation(summary="Set absolute quantity",description="If-Match optionally supplies the cart version; stale version returns 409.",responses={
       @ApiResponse(responseCode="200",description="Quantity updated",content=@Content(schema=@Schema(implementation=ItemMutationResponse.class))),
       @ApiResponse(responseCode="409",description="Stock, limit, version or idempotency conflict")})
    public ResponseEntity<String> update(@PathVariable long itemId,@Valid @RequestBody UpdateQuantityRequest body,@RequestHeader("Idempotency-Key")String key,
       @RequestHeader(name="If-Match",required=false)String expected,HttpServletRequest r){noQuery(r);return reply(carts.update(Customers.current(),itemId,body,key,version(expected)));}
    @DeleteMapping("/items/{itemId}") @Operation(summary="Remove an owned item; 404 if not found")
    public ResponseEntity<Void> remove(@PathVariable long itemId,HttpServletRequest r){noQuery(r);carts.remove(Customers.current(),itemId);return ResponseEntity.noContent().build();}
    @DeleteMapping @Operation(summary="Clear owned cart; preserve cart record")
    public ResponseEntity<Void> clear(HttpServletRequest r){noQuery(r);carts.clear(Customers.current());return ResponseEntity.noContent().build();}
    @GetMapping @Operation(summary="Retrieve own cart; current prices and availability")
    public CartResponse get(HttpServletRequest r){noQuery(r);return carts.cart(Customers.current());}
    @GetMapping("/total") @Operation(summary="Calculate full cart total only when all prices are known")
    public TotalResponse total(HttpServletRequest r){noQuery(r);return carts.total(Customers.current());}
    @PostMapping("/validate") @Operation(summary="Validate current cart without reserving stock")
    public ValidationResponse validate(@RequestBody(required=false)byte[] body,HttpServletRequest r){noQuery(r);if(body!=null&&body.length>0)throw CartException.bad("Validation request must have no body");return carts.validate(Customers.current());}
}
