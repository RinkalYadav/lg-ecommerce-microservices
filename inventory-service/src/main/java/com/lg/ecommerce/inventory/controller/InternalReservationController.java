package com.lg.ecommerce.inventory.controller;

import com.lg.ecommerce.inventory.dto.request.ReserveRequest;
import com.lg.ecommerce.inventory.dto.response.ReservationResponse;
import com.lg.ecommerce.inventory.security.Actors;
import com.lg.ecommerce.inventory.service.InventoryService;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.UUID;

@RestController @RequestMapping("/api/inventory/internal/reservations")
public class InternalReservationController {
    private final InventoryService service;
    public InternalReservationController(InventoryService service){this.service=service;}
    @PostMapping @Operation(summary="Reserve stock (trusted service only)",security=@SecurityRequirement(name="serviceAuth"))
    public ResponseEntity<String> reserve(@Valid @RequestBody ReserveRequest r,@RequestHeader("Idempotency-Key")String key,HttpServletRequest request){Queries.allow(request);return InventoryController.reply(service.reserve(r,key,Actors.service("inventory:reserve")));}
    @PostMapping("/abort") @Operation(summary="Seal an uncertain reserve attempt or replay its existing reservation (trusted caller only)",security=@SecurityRequirement(name="serviceAuth"))
    public ResponseEntity<String> abort(@Valid @RequestBody ReserveRequest r,@RequestHeader("Idempotency-Key")String key,HttpServletRequest request){
        Queries.allow(request);return InventoryController.reply(service.abortReservation(r,key,Actors.service("inventory:release")));
    }
    @GetMapping("/{id}") @Operation(summary="Read reservation (same trusted service)",security=@SecurityRequirement(name="serviceAuth"))
    public ReservationResponse get(@PathVariable UUID id,HttpServletRequest request){Queries.allow(request);return service.reservation(id,Actors.service("inventory:read"));}
    @PostMapping("/{id}/confirm") @Operation(summary="Confirm reservation; deduct stock once",security=@SecurityRequirement(name="serviceAuth"))
    public ResponseEntity<String> confirm(@PathVariable UUID id,@RequestHeader("Idempotency-Key")String key,HttpServletRequest request){Queries.allow(request);return InventoryController.reply(service.transition(id,true,key,Actors.service("inventory:confirm")));}
    @PostMapping("/{id}/release") @Operation(summary="Release reservation; never deduct stock",security=@SecurityRequirement(name="serviceAuth"))
    public ResponseEntity<String> release(@PathVariable UUID id,@RequestHeader("Idempotency-Key")String key,HttpServletRequest request){Queries.allow(request);return InventoryController.reply(service.transition(id,false,key,Actors.service("inventory:release")));}
}
