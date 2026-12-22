package com.lg.ecommerce.cart.service;

import com.lg.ecommerce.cart.client.*;
import com.lg.ecommerce.cart.config.CartLimits;
import com.lg.ecommerce.cart.dto.request.*;
import com.lg.ecommerce.cart.dto.response.*;
import com.lg.ecommerce.cart.enums.*;
import com.lg.ecommerce.cart.exception.*;
import com.lg.ecommerce.cart.security.CustomerPrincipal;
import com.lg.ecommerce.cart.service.impl.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Objects;
@Service
public class CartService {
    private final CartReader reader;
    private final CartTransactions tx;
    private final ProductClient products;
    private final InventoryClient inventory;
    private final CartRules rules;
    private final CartLimits limits;
    private final CartPricing pricing;
    private final MeterRegistry meters;
    public CartService(CartReader reader,CartTransactions tx,ProductClient products,InventoryClient inventory,CartRules rules,CartLimits limits,CartPricing pricing,MeterRegistry meters){
        this.reader=reader;this.tx=tx;this.products=products;this.inventory=inventory;this.rules=rules;this.limits=limits;this.pricing=pricing;this.meters=meters;
    }
    private ProductDetails product(long id){
        var p=products.lookup(id).orElseThrow(()->CartException.missing("Product unavailable"));
        if(!p.supports(limits.currency()))throw CartException.bad("Unsupported product currency");
        return p;
    }
    private void available(long id,int qty,String bearer){
        var stock=inventory.single(id,qty,bearer);
        if(stock.status()==AvailabilityStatus.PRODUCT_UNAVAILABLE)throw CartException.missing("Product unavailable");
        if(!Boolean.TRUE.equals(stock.available()))throw CartException.conflict("Requested quantity exceeds available stock");
    }
    public OperationReply add(CustomerPrincipal customer,AddItemRequest request,String idempotencyKey){
        long id=request.productId();CartRules.positive(id);if(request.quantity()<1)throw CartException.bad("Quantity must be positive");
        var key=OperationKey.of(customer.id(),OperationType.ADD,idempotencyKey,id+":"+request.quantity());
        for(int attempt=0;attempt<limits.maxAddAttempts();attempt++){
            var replay=tx.replay(key);if(replay.isPresent())return replay.get();
            var snapshot=reader.snapshot(customer.id());
            try{
                int finalQty=rules.proposed(snapshot,id,request.quantity(),true);
                var p=product(id);available(id,finalQty,customer.bearerToken());
                return tx.add(key,snapshot,p,request.quantity(),finalQty);
            }
            catch(StaleCartException e){meters.counter("cart.concurrency.conflicts").increment();}
            catch(DataIntegrityViolationException e){
                // Unique-key loser is read in a new transaction / persistence context, NEVER the failed transaction.
                var winner=tx.replay(key);if(winner.isPresent())return winner.get();
                if(snapshot.cartId()!=null||reader.snapshot(customer.id()).cartId()==null)throw CartException.conflict("Cart database constraint conflict");
                meters.counter("cart.concurrency.conflicts").increment();
            }catch(CartException e){
                var winner=tx.replay(key);if(winner.isPresent())return winner.get();
                throw e;
            }
        }
        var replay=tx.replay(key);if(replay.isPresent())return replay.get();
        throw new StaleCartException();
    }
    public OperationReply update(CustomerPrincipal customer,long itemId,UpdateQuantityRequest request,String idempotencyKey,Long expectedVersion){
        CartRules.positive(itemId);if(request.quantity()<1)throw CartException.bad("Quantity must be positive");
        var key=OperationKey.of(customer.id(),OperationType.UPDATE,idempotencyKey,itemId+":"+request.quantity()+":"+expectedVersion);
        var replay=tx.replay(key);if(replay.isPresent())return replay.get();
        try{
            var snapshot=reader.snapshot(customer.id());var item=snapshot.byId(itemId).orElseThrow(()->CartException.missing("Cart item not found"));
            if(expectedVersion!=null&&!Objects.equals(expectedVersion,snapshot.version()))throw new StaleCartException();
            rules.proposed(snapshot,item.productId(),request.quantity(),false);
            var p=product(item.productId());available(item.productId(),request.quantity(),customer.bearerToken());
            return tx.update(key,snapshot,itemId,p,request.quantity());
        }catch(DataIntegrityViolationException e){return tx.replay(key).orElseThrow(()->CartException.conflict("Cart database constraint conflict"));}
         catch(CartException e){var winner=tx.replay(key);if(winner.isPresent())return winner.get();throw e;}
    }
    public void remove(CustomerPrincipal customer,long itemId){CartRules.positive(itemId);tx.remove(customer.id(),itemId);}
    public void clear(CustomerPrincipal customer){tx.clear(customer.id());}
    public CartResponse cart(CustomerPrincipal customer){return pricing.view(reader.snapshot(customer.id()),customer.bearerToken(),false);}
    public TotalResponse total(CustomerPrincipal customer){return TotalResponse.from(cart(customer));}
    public ValidationResponse validate(CustomerPrincipal customer){
        var snapshot=reader.snapshot(customer.id());var response=pricing.view(snapshot,customer.bearerToken(),true);
        if(!reader.unchanged(customer.id(),snapshot))throw new StaleCartException();
        boolean valid=!snapshot.items().isEmpty()&&rules.withinLimits(snapshot)&&response.allItemsAvailable()&&response.pricingComplete()&&response.availabilityComplete();
        meters.counter("cart.validation","result",valid?"valid":"invalid").increment();
        return new ValidationResponse(valid,snapshot.version(),response.allItemsAvailable(),response.pricingComplete(),response.availabilityComplete(),
            response.items().stream().anyMatch(i->Boolean.TRUE.equals(i.priceChanged())),response.items().stream().map(i->new ValidationResponse.Item(i.productId(),i.quantity(),i.available(),i.availabilityStatus())).toList(),
            valid?"Cart validated; no stock is reserved":"One or more cart items require attention, or cart is empty");
    }
}
