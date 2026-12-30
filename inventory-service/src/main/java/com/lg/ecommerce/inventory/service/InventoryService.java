package com.lg.ecommerce.inventory.service;

import com.lg.ecommerce.inventory.client.*;
import com.lg.ecommerce.inventory.dto.request.*;
import com.lg.ecommerce.inventory.dto.response.*;
import com.lg.ecommerce.inventory.entity.*;
import com.lg.ecommerce.inventory.enums.*;
import com.lg.ecommerce.inventory.exception.InventoryException;
import com.lg.ecommerce.inventory.mapper.InventoryMapper;
import com.lg.ecommerce.inventory.repository.*;
import com.lg.ecommerce.inventory.security.*;
import com.lg.ecommerce.inventory.service.impl.InventoryTransactions;
import com.lg.ecommerce.inventory.service.impl.InventoryTransactions.Key;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import tools.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Service
public class InventoryService {
    private final InventoryTransactions tx;
    private final InventoryRepository inventories;
    private final StockReservationRepository reservations;
    private final StockMovementRepository movements;
    private final ProductClient products;
    private final ObjectMapper json;
    private final MeterRegistry meters;
    public InventoryService(InventoryTransactions tx,InventoryRepository inventories,StockReservationRepository reservations,
       StockMovementRepository movements,ProductClient products,ObjectMapper json,MeterRegistry meters){
        this.tx=tx;this.inventories=inventories;this.reservations=reservations;this.movements=movements;this.products=products;this.json=json;this.meters=meters;
    }
    private static String hash(String value){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private Key key(OperationType type,String actor,String key,Object body){
        if(key==null||!key.matches("[A-Za-z0-9._:-]{1,128}"))throw InventoryException.bad("Invalid Idempotency-Key");
        return new Key(type,actor,hash(key),hash(json.writeValueAsString(body)));
    }
    private OperationReply execute(Key key, Supplier<OperationReply> action) {
        try {
            return tx.execute(key, action);
        } catch (DataIntegrityViolationException e) {

            var replay = tx.replay(key);

            if (replay.isPresent()) {
                return replay.get();
            }

            org.slf4j.LoggerFactory.getLogger(InventoryService.class)
                    .error("DATABASE ROOT CAUSE: {}",
                            e.getMostSpecificCause().getMessage());

            throw InventoryException.conflict(
                    "Duplicate resource or database constraint conflict"
            );
        }
    }
    private Inventory inventory(long id){positive(id);return inventories.findByProductId(id).orElseThrow(()->InventoryException.missing("Inventory not found"));}
    private static void positive(long id){if(id<1)throw InventoryException.bad("Invalid product ID");}
    public OperationReply initialize(InitializeRequest r,String token,CurrentAccount user){
        positive(r.productId());tx.quantity(r.initialQuantity(),true);
        var k=key(OperationType.INITIALIZE,Actors.identity(user),token,r);
        var existing=inventories.findByProductId(r.productId());
        if(existing.isPresent()){InventoryTransactions.owner(user,existing.get().getSellerId());var replay=tx.replay(k);if(replay.isPresent())return replay.get();}
        var p=products.metadata(r.productId());InventoryTransactions.owner(user,p.sellerId());
        if(p.deleted())throw InventoryException.missing("Product not found");
        return execute(k,()->tx.initialize(r,p.sellerId(),user));
    }
    public OperationReply adjust(long id,AdjustmentRequest r,boolean add,String token,CurrentAccount user){
        var i=inventory(id);InventoryTransactions.owner(user,i.getSellerId());tx.quantity(r.quantity(),false);
        var normalized=new AdjustmentRequest(r.quantity(),r.reason().strip());var k=key(add?OperationType.ADD:OperationType.REMOVE,Actors.identity(user),token,List.of(id,normalized));
        var replay=tx.replay(k);if(replay.isPresent())return replay.get();
        var p=products.metadata(id);
        if(p.sellerId().longValue()!=i.getSellerId().longValue())throw InventoryException.conflict("Inventory product ownership mismatch");
        if(p.deleted()&&!"ADMIN".equals(user.role()))throw InventoryException.forbidden();
        return execute(k,()->tx.adjust(id,normalized,add,user));
    }
    @org.springframework.transaction.annotation.Transactional(readOnly=true)
    public InventoryResponse get(long id,Object actor){
        var i=inventory(id);
        if(actor instanceof CurrentAccount user)InventoryTransactions.owner(user,i.getSellerId());
        else if(!(actor instanceof ServicePrincipal service&&service.has("inventory:stock-read")))throw InventoryException.forbidden();
        return InventoryMapper.inventory(i);
    }
    @org.springframework.transaction.annotation.Transactional(readOnly=true)
    public PageResponse<InventoryResponse> seller(CurrentAccount user,Pageable page){
        if(!"SELLER".equals(user.role()))throw InventoryException.forbidden();
        return PageResponse.from(inventories.findAll((root,q,cb)->cb.equal(root.get("sellerId"),user.id()),page).map(InventoryMapper::inventory));
    }
    @org.springframework.transaction.annotation.Transactional(readOnly=true)
    public PageResponse<InventoryResponse> admin(CurrentAccount user,Long product,Long seller,Integer threshold,Boolean out,Pageable page){
        if(!"ADMIN".equals(user.role()))throw InventoryException.forbidden();
        if(product!=null)positive(product);if(seller!=null)positive(seller);if(threshold!=null)tx.quantity(threshold,true);
        Specification<Inventory> spec=(root,q,cb)->{
            var predicates=new ArrayList<jakarta.persistence.criteria.Predicate>();
            if(product!=null)predicates.add(cb.equal(root.get("productId"),product));
            if(seller!=null)predicates.add(cb.equal(root.get("sellerId"),seller));
            var available=cb.diff(root.<Integer>get("totalQuantity"),root.<Integer>get("reservedQuantity"));
            if(threshold!=null)predicates.add(cb.le(available,threshold));
            if(out!=null)predicates.add(out?cb.equal(available,0):cb.gt(available,0));
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        return PageResponse.from(inventories.findAll(spec,page).map(InventoryMapper::inventory));
    }
    @org.springframework.transaction.annotation.Transactional(readOnly=true)
    public PageResponse<MovementResponse> history(long id,CurrentAccount user,StockMovementType type,Pageable page){
        var i=inventory(id);InventoryTransactions.owner(user,i.getSellerId());
        return PageResponse.from((type==null?movements.findByInventory_Id(i.getId(),page):movements.findByInventory_IdAndMovementType(i.getId(),type,page)).map(InventoryMapper::movement));
    }
    private AvailabilityResponse availability(long id,Integer quantity,Inventory i){
        int available=i==null?0:i.getAvailableQuantity();
        boolean sufficient=available>0&&(quantity==null||available>=quantity);
        return new AvailabilityResponse(id,quantity==null?sufficient:null,quantity,quantity==null?null:sufficient,
           i==null?"NOT_INITIALIZED":sufficient?"IN_STOCK":"OUT_OF_STOCK");
    }
    public AvailabilityResponse availability(long id,Integer quantity){
        positive(id);if(quantity!=null)tx.quantity(quantity,false);products.visible(id);
        return availability(id,quantity,inventories.findByProductId(id).orElse(null));
    }
    public BatchResponse batch(BatchRequest r){
        Set<Long> ids=new LinkedHashSet<>();
        for(var item:r.items()){positive(item.productId());tx.quantity(item.quantity(),false);if(!ids.add(item.productId()))throw InventoryException.bad("Duplicate product ID");}
        ids.forEach(products::visible);
        var rows=inventories.findByProductIdIn(ids).stream().collect(Collectors.toMap(Inventory::getProductId,i->i));
        var result=r.items().stream().map(item->availability(item.productId(),item.quantity(),rows.get(item.productId()))).toList();
        return new BatchResponse(result.stream().allMatch(x->Boolean.TRUE.equals(x.available())),result);
    }
    public OperationReply reserve(ReserveRequest r,String token,ServicePrincipal caller){
        if(!caller.has("inventory:reserve"))throw InventoryException.forbidden();
        positive(r.productId());positive(r.requesterId());tx.quantity(r.quantity(),false);
        var normalized=new ReserveRequest(r.productId(),r.quantity(),r.referenceId().strip(),r.requesterId());
        var k=key(OperationType.RESERVE,Actors.identity(caller),token,normalized);
        try{
            var replay=tx.replay(k);if(replay.isPresent())return replay.get();
            var p=products.metadata(r.productId());if(!p.visible())throw InventoryException.missing("Product not found");
            return execute(k,()->tx.reserve(normalized,caller,p.sellerId()));
        }catch(RuntimeException e){meters.counter("inventory.reservations.failed").increment();throw e;}
    }
    /**
     * Seal the exact reserve operation (same caller, key, normalized fingerprint).
     * If reserve won, replay its reservation ID. If abort won, a durable 409 tombstone
     * prevents a delayed request with this key from ever creating a stock hold.
     * No Product call: compensation must work even if Product Service is unavailable.
     */
    public OperationReply abortReservation(ReserveRequest r,String token,ServicePrincipal caller){
        if(!caller.has("inventory:release"))throw InventoryException.forbidden();
        positive(r.productId());positive(r.requesterId());tx.quantity(r.quantity(),false);
        var normalized=new ReserveRequest(r.productId(),r.quantity(),r.referenceId().strip(),r.requesterId());
        var k=key(OperationType.RESERVE,Actors.identity(caller),token,normalized);
        return execute(k,()->new OperationReply(409,json.writeValueAsString(Map.of("status",409,"message","Reservation attempt closed",
            "reservationAborted",true,"referenceId",normalized.referenceId(),"productId",normalized.productId(),"quantity",normalized.quantity(),"requesterId",normalized.requesterId()))));
    }
    @org.springframework.transaction.annotation.Transactional(readOnly=true)
    public ReservationResponse reservation(UUID id,ServicePrincipal caller){
        if(!caller.has("inventory:read"))throw InventoryException.forbidden();
        var r=reservations.findByReservationId(id).orElseThrow(()->InventoryException.missing("Reservation not found"));
        if(!r.getTrustedCaller().equals(caller.identity()))throw InventoryException.forbidden();
        return InventoryMapper.reservation(r);
    }
    public OperationReply transition(UUID id,boolean confirm,String token,ServicePrincipal caller){
        if(!caller.has(confirm?"inventory:confirm":"inventory:release"))throw InventoryException.forbidden();
        var k=key(confirm?OperationType.CONFIRM:OperationType.RELEASE,Actors.identity(caller),token,id);
        return execute(k,()->tx.transition(id,confirm,caller));
    }
}
