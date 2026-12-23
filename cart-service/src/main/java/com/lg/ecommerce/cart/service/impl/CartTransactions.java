package com.lg.ecommerce.cart.service.impl;

import com.lg.ecommerce.cart.entity.*;
import com.lg.ecommerce.cart.repository.*;
import com.lg.ecommerce.cart.client.ProductDetails;
import com.lg.ecommerce.cart.service.*;
import com.lg.ecommerce.cart.exception.*;
import com.lg.ecommerce.cart.mapper.CartMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.slf4j.*;
@Service
public class CartTransactions{
    private final CartRepository carts;
    private final CartItemRepository items;
    private final CartOperationRepository ops;
    private final CartRules rules;
    private final ObjectMapper json;
    private final Clock clock;
    private final MeterRegistry meters;
    private static final Logger log=LoggerFactory.getLogger(CartTransactions.class);
    public CartTransactions(CartRepository carts,CartItemRepository items,CartOperationRepository ops,CartRules rules,ObjectMapper json,Clock clock,MeterRegistry meters){
        this.carts=carts;this.items=items;this.ops=ops;this.rules=rules;this.json=json;this.clock=clock;this.meters=meters;
    }
    private LocalDateTime now(){return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);}
    public Optional<OperationReply> replay(OperationKey key){
        return ops.findByCustomerIdAndOperationTypeAndKeyHash(key.customerId(),key.type(),key.hash()).map(o->{
            if(!o.getRequestFingerprint().equals(key.fingerprint()))throw CartException.conflict("Idempotency key already used with a different request");
            meters.counter("cart.idempotency.replays").increment();return new OperationReply(o.getResponseStatus(),o.getResponseSnapshot());
        });
    }
    private CartOperation claim(OperationKey key){return ops.saveAndFlush(new CartOperation(key.customerId(),key.type(),key.hash(),key.fingerprint(),now()));}
    private void committed(String event){
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            @Override public void afterCommit(){meters.counter("cart.operations","operation",event).increment();log.info("Cart operation committed: {}",event);}
        });
    }
    private Cart locked(long customer,CartSnapshot expected){
        var c=carts.lockCustomer(customer).orElseThrow(StaleCartException::new);
        if(!Objects.equals(c.getId(),expected.cartId())||!Objects.equals(c.getVersion(),expected.version()))throw new StaleCartException();
        return c;
    }
    @Transactional
    public OperationReply add(OperationKey key,CartSnapshot expected,ProductDetails p,int addition,int validatedQuantity){
        var old=replay(key);if(old.isPresent())return old.get();
        CartOperation op=claim(key);
        Cart c;
        // Do not take a locking gap read for a nonexistent cart. Unique customer constraint resolves first-insert races.
        if(expected.cartId()==null){
            c=carts.saveAndFlush(new Cart(key.customerId(),now()));committed("create");
        }else c=locked(key.customerId(),expected);
        var snapshot=CartMapper.snapshot(c);
        int proposed=rules.proposed(snapshot,p.id(),addition,true);
        if(proposed!=validatedQuantity)throw new StaleCartException();
        var existing=c.getItems().stream().filter(i->i.getProductId().equals(p.id())).findFirst();
        var at=now();boolean created=existing.isEmpty();
        CartItem item;
        if(created){
            item=new CartItem(c,p.id(),p.sellerId(),p.name(),p.sku(),proposed,p.price(),p.currency(),at);
            c.add(item);items.save(item);
        }else{item=existing.get();item.update(p.sellerId(),p.name(),p.sku(),proposed,p.price(),p.currency(),at);}
        c.touch(at);carts.flush(); // flush parent and item before serializing actual committed version / ID
        String body=json.writeValueAsString(CartMapper.mutation(c,item));
        int status=created?201:200;op.complete(status,body);ops.flush();committed("add");
        return new OperationReply(status,body);
    }
    @Transactional
    public OperationReply update(OperationKey key,CartSnapshot expected,long itemId,ProductDetails p,int quantity){
        var old=replay(key);if(old.isPresent())return old.get();
        var op=claim(key);var c=locked(key.customerId(),expected);
        var item=c.getItems().stream().filter(i->i.getId()==itemId).findFirst().orElseThrow(()->CartException.missing("Cart item not found"));
        if(!item.getProductId().equals(p.id()))throw new StaleCartException();
        rules.proposed(CartMapper.snapshot(c),p.id(),quantity,false);
        var at=now();item.update(p.sellerId(),p.name(),p.sku(),quantity,p.price(),p.currency(),at);
        c.touch(at);carts.flush();
        String body=json.writeValueAsString(CartMapper.mutation(c,item));
        op.complete(200,body);ops.flush();committed("update");return new OperationReply(200,body);
    }
    @Transactional
    public void remove(long customer,long itemId){
        var c=carts.lockCustomer(customer).orElseThrow(()->CartException.missing("Cart item not found"));
        var item=c.getItems().stream().filter(i->i.getId()==itemId).findFirst().orElseThrow(()->CartException.missing("Cart item not found"));
        c.remove(item);c.touch(now());carts.flush();committed("remove");
    }
    @Transactional
    public void clear(long customer){
        var found=carts.lockCustomer(customer);
        if(found.isEmpty()||found.get().getItems().isEmpty())return;
        var c=found.get();c.clear();c.touch(now());carts.flush();committed("clear");
    }

    @Transactional
    public OperationReply cleanupPaidOrder(OperationKey key,long cartId,long version){
        var replay=replay(key);if(replay.isPresent())return replay.get();
        var c=carts.lockCustomer(key.customerId());
        replay=replay(key);if(replay.isPresent())return replay.get();
        var op=claim(key);String result="SKIPPED_VERSION";
        if(c.isPresent()&&Objects.equals(c.get().getId(),cartId)&&Objects.equals(c.get().getVersion(),version)){
            if(!c.get().getItems().isEmpty()){c.get().clear();c.get().touch(now());carts.flush();committed("paid_cleanup");}
            result="CLEARED";
        }
        String body=json.writeValueAsString(Map.of("result",result));
        op.complete(200,body);ops.flush();return new OperationReply(200,body);
    }
}
