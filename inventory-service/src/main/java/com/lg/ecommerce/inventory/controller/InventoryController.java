package com.lg.ecommerce.inventory.controller;

import com.lg.ecommerce.inventory.dto.request.*;
import com.lg.ecommerce.inventory.dto.response.*;
import com.lg.ecommerce.inventory.service.*;
import com.lg.ecommerce.inventory.security.Actors;
import com.lg.ecommerce.inventory.enums.StockMovementType;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.util.*;

@RestController @RequestMapping("/api/inventory")
public class InventoryController {
    private final InventoryService service;
    private static final Set<String> STOCK_SORT=Set.of("id","productId","sellerId","totalQuantity","reservedQuantity","createdAt","updatedAt");
    private static final Set<String> MOVEMENT_SORT=Set.of("id","createdAt","movementType","quantity");
    public InventoryController(InventoryService service){this.service=service;}
    static ResponseEntity<String> reply(OperationReply reply){return ResponseEntity.status(reply.status()).contentType(MediaType.APPLICATION_JSON).body(reply.json());}
    @GetMapping("/test") @Operation(summary="Authenticated service verification",security=@SecurityRequirement(name="bearerAuth"))
    public Map<String,String> test(HttpServletRequest request){Queries.allow(request);return Map.of("message","Inventory Service is running");}
    @PostMapping @Operation(summary="Initialize inventory (owning SELLER or ADMIN)",security=@SecurityRequirement(name="bearerAuth"),responses={@ApiResponse(responseCode="201",description="Created"),@ApiResponse(responseCode="409",description="Duplicate or idempotency conflict")})
    public ResponseEntity<String> initialize(@Valid @RequestBody InitializeRequest r,@RequestHeader("Idempotency-Key")String key,HttpServletRequest request){Queries.allow(request);return reply(service.initialize(r,key,Actors.user()));}
    @GetMapping("/{productId}") @Operation(summary="Private inventory (owner, ADMIN or scoped service)",security=@SecurityRequirement(name="bearerAuth"))
    public InventoryResponse get(@PathVariable long productId,HttpServletRequest request){Queries.allow(request);return service.get(productId,Actors.principal());}
    @PostMapping("/{productId}/stock/add") @Operation(summary="Add physical stock (owning SELLER or ADMIN)",security=@SecurityRequirement(name="bearerAuth"))
    public ResponseEntity<String> add(@PathVariable long productId,@Valid @RequestBody AdjustmentRequest r,@RequestHeader("Idempotency-Key")String key,HttpServletRequest request){Queries.allow(request);return reply(service.adjust(productId,r,true,key,Actors.user()));}
    @PostMapping("/{productId}/stock/remove") @Operation(summary="Remove unreserved stock (owning SELLER or ADMIN)",security=@SecurityRequirement(name="bearerAuth"))
    public ResponseEntity<String> remove(@PathVariable long productId,@Valid @RequestBody AdjustmentRequest r,@RequestHeader("Idempotency-Key")String key,HttpServletRequest request){Queries.allow(request);return reply(service.adjust(productId,r,false,key,Actors.user()));}
    @GetMapping("/my-inventory") @Operation(summary="Seller inventory",security=@SecurityRequirement(name="bearerAuth"))
    public PageResponse<InventoryResponse> seller(@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="10")int size,@RequestParam(defaultValue="createdAt,desc")String sort,HttpServletRequest request){
        Queries.allow(request,"page","size","sort");return service.seller(Actors.user(),Queries.page(page,size,sort,STOCK_SORT));}
    @GetMapping("/admin") @Operation(summary="Administrator inventory",security=@SecurityRequirement(name="bearerAuth"))
    public PageResponse<InventoryResponse> admin(@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="10")int size,@RequestParam(defaultValue="createdAt,desc")String sort,
        @RequestParam(required=false)Long productId,@RequestParam(required=false)Long sellerId,@RequestParam(required=false)Integer lowStockThreshold,@RequestParam(required=false)Boolean outOfStock,HttpServletRequest request){
        Queries.allow(request,"page","size","sort","productId","sellerId","lowStockThreshold","outOfStock");return service.admin(Actors.user(),productId,sellerId,lowStockThreshold,outOfStock,Queries.page(page,size,sort,STOCK_SORT));}
    @GetMapping("/{productId}/movements") @Operation(summary="Stock movement history (owning SELLER or ADMIN)",security=@SecurityRequirement(name="bearerAuth"))
    public PageResponse<MovementResponse> history(@PathVariable long productId,@RequestParam(required=false)StockMovementType movementType,
      @RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="10")int size,@RequestParam(defaultValue="createdAt,desc")String sort,HttpServletRequest request){
        Queries.allow(request,"page","size","sort","movementType");return service.history(productId,Actors.user(),movementType,Queries.page(page,size,sort,MOVEMENT_SORT));}
    @GetMapping("/{productId}/availability") @Operation(summary="Public stock availability")
    public AvailabilityResponse availability(@PathVariable long productId,@RequestParam(required=false)Integer quantity,HttpServletRequest request){Queries.allow(request,"quantity");return service.availability(productId,quantity);}
    @PostMapping("/availability/batch") @Operation(summary="Batch availability (authenticated)",security=@SecurityRequirement(name="bearerAuth"))
    public BatchResponse batch(@Valid @RequestBody BatchRequest r,HttpServletRequest request){Queries.allow(request);return service.batch(r);}
}
