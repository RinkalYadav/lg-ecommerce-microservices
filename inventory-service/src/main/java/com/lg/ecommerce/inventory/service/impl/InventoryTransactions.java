package com.lg.ecommerce.inventory.service.impl;

import com.lg.ecommerce.inventory.entity.*;
import com.lg.ecommerce.inventory.enums.*;
import com.lg.ecommerce.inventory.repository.*;
import com.lg.ecommerce.inventory.dto.request.*;
import com.lg.ecommerce.inventory.dto.response.*;
import com.lg.ecommerce.inventory.mapper.InventoryMapper;
import com.lg.ecommerce.inventory.security.*;
import com.lg.ecommerce.inventory.exception.InventoryException;
import com.lg.ecommerce.inventory.service.OperationReply;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.PageRequest;
import tools.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.slf4j.*;

@Service
public class InventoryTransactions {
    private final com.lg.ecommerce.inventory.events.OutboxWriter eventOutbox;
    @Value("${events.topic.inventory:lg.inventory.v1}") private String inventoryTopic;
    private final InventoryRepository inventories;
    private final StockReservationRepository reservations;
    private final StockMovementRepository movements;
    private final InventoryOperationRepository operations;
    private final ObjectMapper json;
    private final Clock clock;
    private final int max,ttl;
    private final MeterRegistry meters;
    private static final Logger log=LoggerFactory.getLogger(InventoryTransactions.class);
    public InventoryTransactions(InventoryRepository inventories,StockReservationRepository reservations,StockMovementRepository movements,
        InventoryOperationRepository operations,ObjectMapper json,Clock clock,MeterRegistry meters,com.lg.ecommerce.inventory.events.OutboxWriter eventOutbox,
        @Value("${inventory.max-quantity:1000000}") int max,@Value("${inventory.reservation.expiration-minutes:15}") int ttl){
        if(max<1||max>1000000000||ttl<1||ttl>1440)throw new IllegalArgumentException("Invalid inventory configuration");
        this.eventOutbox=eventOutbox;this.inventories=inventories;this.reservations=reservations;this.movements=movements;this.operations=operations;this.json=json;this.clock=clock;this.max=max;this.ttl=ttl;this.meters=meters;
    }
    public LocalDateTime now(){return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC).truncatedTo(java.time.temporal.ChronoUnit.MICROS);}
    public void quantity(int q,boolean zero){if(q<(zero?0:1)||q>max)throw InventoryException.bad("Invalid stock quantity");}
    public static void owner(CurrentAccount user,long seller){
        if(!user.enabled()||!("ADMIN".equals(user.role())||("SELLER".equals(user.role())&&user.id()==seller)))throw InventoryException.forbidden();
    }
    private Inventory lock(long id){return inventories.lockProduct(id).orElseThrow(()->InventoryException.missing("Inventory not found"));}
    private StockReservation lockReservation(UUID id){return reservations.lockReservation(id).orElseThrow(()->InventoryException.missing("Reservation not found"));}
    private void committed(String event){
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            @Override public void afterCommit(){meters.counter("inventory.operations","operation",event).increment();log.info("Inventory operation committed: {}",event);}
        });
    }
    private void movement(Inventory i,StockMovementType type,int qty,int oldTotal,int oldReserved,String reference,UUID reservation,String actor,String reason,LocalDateTime at){
        var movement=movements.save(new StockMovement(i,type,qty,oldTotal,oldReserved,reference,reservation,actor,reason,at));
        var data=new LinkedHashMap<String,Object>();
        data.put("productId",i.getProductId()); data.put("movementType",type.name()); data.put("quantity",qty);
        data.put("previousTotal",oldTotal); data.put("previousReserved",oldReserved);
        data.put("total",i.getTotalQuantity()); data.put("reserved",i.getReservedQuantity()); data.put("available",i.getAvailableQuantity());
        if(reservation!=null)data.put("reservationId",reservation.toString());
        // Only a canonical order reservation reference is included, never free-form reason/actor.
        if(reference!=null&&reference.matches("LG-[0-9]{8}-[0-9A-F]{8}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{12}-[0-9]+"))
            data.put("orderNumber",reference.substring(0,48));
        String key=Long.toString(i.getProductId());
        eventOutbox.append(movement.getMovementId(),inventoryTopic,"InventoryChanged",key,key,
            data.getOrDefault("orderNumber",key).toString(),data);
        committed(type.name().toLowerCase(Locale.ROOT));
    }
    private OperationReply response(int status,Object body){return new OperationReply(status,json.writeValueAsString(body));}
    public record Key(OperationType type,String actor,String hash,String fingerprint){}
    public Optional<OperationReply> replay(Key key){
        return operations.findByRequesterIdentityAndOperationTypeAndKeyHash(key.actor(),key.type(),key.hash()).map(o->{
            if(!o.getRequestFingerprint().equals(key.fingerprint()))throw InventoryException.conflict("Idempotency key already used with a different request");
            meters.counter("inventory.idempotency.replays").increment();
            return new OperationReply(o.getResultStatus(),o.getResponseSnapshot());
        });
    }
    // Outer facade invokes this public method through the Spring proxy. A unique-key race
    // aborts this transaction; replay is looked up by the facade in a fresh transaction.
    @Transactional
    public OperationReply execute(Key key,Supplier<OperationReply> work){
        var previous=replay(key);if(previous.isPresent())return previous.get();
        var op=operations.saveAndFlush(new InventoryOperation(key.type(),key.actor(),key.hash(),key.fingerprint(),now()));
        OperationReply result=work.get();
        op.complete(result.status(),result.json());
        return result;
    }
    // Called only by execute's supplier, in its transaction; no downstream HTTP here.
    @Transactional(propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public OperationReply initialize(InitializeRequest r,long seller,CurrentAccount user){
        owner(user,seller);quantity(r.initialQuantity(),true);
        if(inventories.findByProductId(r.productId()).isPresent())throw InventoryException.conflict("Inventory already exists");
        var at=now(); Inventory i=inventories.saveAndFlush(new Inventory(r.productId(),seller,r.initialQuantity(),at));
        movement(i,StockMovementType.INITIAL_STOCK,r.initialQuantity(),0,0,null,null,Actors.identity(user),"Initialization",at);
        return response(201,InventoryMapper.inventory(i));
    }
    @Transactional(propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public OperationReply adjust(long id,AdjustmentRequest r,boolean add,CurrentAccount user){
        quantity(r.quantity(),false);Inventory i=lock(id);owner(user,i.getSellerId());
        int total=i.getTotalQuantity(),reserved=i.getReservedQuantity();
        if(!add&&r.quantity()>i.getAvailableQuantity())throw InventoryException.conflict("Insufficient available stock");
        long next=add?(long)total+r.quantity():total-r.quantity();
        if(next>max)throw InventoryException.bad("Maximum stock quantity exceeded");
        var at=now();i.change((int)next,reserved,at);
        movement(i,add?StockMovementType.STOCK_ADDED:StockMovementType.STOCK_REMOVED,r.quantity(),total,reserved,null,null,Actors.identity(user),r.reason().strip(),at);
        return response(200,InventoryMapper.inventory(i));
    }
    @Transactional(propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public OperationReply reserve(ReserveRequest r,ServicePrincipal caller,long productSeller){
        quantity(r.quantity(),false);var i=lock(r.productId());
        if(i.getSellerId()!=productSeller)throw InventoryException.conflict("Inventory product ownership mismatch");
        if(reservations.lockReference(i.getId(),r.requesterId(),r.referenceId()).isPresent())throw InventoryException.conflict("Reservation reference already exists");
        if(r.quantity()>i.getAvailableQuantity())throw InventoryException.conflict("Insufficient available stock");
        int total=i.getTotalQuantity(),reserved=i.getReservedQuantity();var at=now();
        i.change(total,reserved+r.quantity(),at);
        var reservation=reservations.saveAndFlush(new StockReservation(i,r.referenceId(),r.requesterId(),caller.identity(),r.quantity(),at,at.plusMinutes(ttl)));
        movement(i,StockMovementType.STOCK_RESERVED,r.quantity(),total,reserved,r.referenceId(),reservation.getReservationId(),Actors.identity(caller),"Stock reserved",at);
        return response(201,InventoryMapper.reservation(reservation));
    }
    @Transactional(propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public OperationReply transition(UUID id,boolean confirm,ServicePrincipal caller){
        long product=reservations.findProductId(id).orElseThrow(()->InventoryException.missing("Reservation not found"));
        Inventory inv=lock(product);StockReservation r=lockReservation(id);
        if(!r.getTrustedCaller().equals(caller.identity()))throw InventoryException.forbidden();
        var desired=confirm?ReservationStatus.CONFIRMED:ReservationStatus.RELEASED;
        if(r.getStatus()==desired)return response(200,InventoryMapper.reservation(r));
        if(r.getStatus()!=ReservationStatus.RESERVED)throw InventoryException.conflict("Invalid reservation state");
        var at=now();
        if(!r.getExpiresAt().isAfter(at)){
            applyTransition(inv,r,ReservationStatus.EXPIRED,"scheduler",at);
            // Return a result, not an exception: expiration must commit even on 409.
            return response(409,Map.of("status",409,"message","Reservation expired"));
        }
        applyTransition(inv,r,desired,Actors.identity(caller),at);
        return response(200,InventoryMapper.reservation(r));
    }
    private void applyTransition(Inventory i,StockReservation r,ReservationStatus desired,String actor,LocalDateTime at){
        int total=i.getTotalQuantity(),reserved=i.getReservedQuantity(),qty=r.getQuantity();
        boolean confirmed=desired==ReservationStatus.CONFIRMED;
        i.change(confirmed?total-qty:total,reserved-qty,at);r.transition(desired,at);
        var type=switch(desired){case CONFIRMED->StockMovementType.STOCK_DEDUCTED;case RELEASED->StockMovementType.RESERVATION_RELEASED;case EXPIRED->StockMovementType.RESERVATION_EXPIRED;default->throw new IllegalStateException("Invalid transition");};
        movement(i,type,qty,total,reserved,r.getReferenceId(),r.getReservationId(),actor,desired.name(),at);
    }
    @Transactional
    public boolean expire(UUID id){
        var product=reservations.findProductId(id);if(product.isEmpty())return false;
        Inventory i=lock(product.get());StockReservation r=lockReservation(id);var at=now();
        if(r.getStatus()!=ReservationStatus.RESERVED||r.getExpiresAt().isAfter(at))return false;
        applyTransition(i,r,ReservationStatus.EXPIRED,"scheduler",at);return true;
    }
    @Transactional(readOnly=true)
    public List<UUID> expired(int batch){return reservations.findExpired(ReservationStatus.RESERVED,now(),PageRequest.of(0,batch));}
}
