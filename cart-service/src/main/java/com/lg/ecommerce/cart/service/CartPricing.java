package com.lg.ecommerce.cart.service;

import com.lg.ecommerce.cart.dto.response.*;
import com.lg.ecommerce.cart.client.*;
import com.lg.ecommerce.cart.enums.AvailabilityStatus;
import com.lg.ecommerce.cart.config.CartLimits;
import com.lg.ecommerce.cart.exception.CartException;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.stereotype.Component;
import io.micrometer.core.instrument.MeterRegistry;
@Component
public class CartPricing {
    private final ProductClient products;
    private final InventoryClient inventory;
    private final CartLimits limits;
    private final MeterRegistry meters;
    public CartPricing(ProductClient products,InventoryClient inventory,CartLimits limits,MeterRegistry meters){this.products=products;this.inventory=inventory;this.limits=limits;this.meters=meters;}
    // No DB transaction exists in this class. The cart is an immutable local snapshot.
    public CartResponse view(CartSnapshot cart,String bearer,boolean strict){
        Map<Long,ProductDetails> verified=new LinkedHashMap<>();
        Map<Long,AvailabilityStatus> issues=new HashMap<>();
        for(var item:cart.items()){
            try{
                var product=products.lookup(item.productId());
                if(product.isEmpty()){issues.put(item.productId(),AvailabilityStatus.PRODUCT_UNAVAILABLE);continue;}
                var p=product.get();if(!p.supports(limits.currency())){issues.put(item.productId(),AvailabilityStatus.UNSUPPORTED_CURRENCY);continue;}
                verified.put(item.productId(),p);
            }catch(CartException e){if(strict||e.status()!=503)throw e;issues.put(item.productId(),AvailabilityStatus.VERIFICATION_UNAVAILABLE);}
        }
        Map<Long,InventoryClient.Stock> stocks;
        try{stocks=inventory.batch(cart.items().stream().filter(i->verified.containsKey(i.productId())).map(i->new InventoryClient.Requested(i.productId(),i.quantity())).toList(),bearer);}
        catch(CartException e){if(strict||e.status()!=503)throw e;stocks=Map.of();}
        List<CartItemResponse> results=new ArrayList<>();
        BigDecimal partial=BigDecimal.ZERO.setScale(2);
        boolean pricingComplete=true,availabilityComplete=true,allAvailable=true;
        for(var item:cart.items()){
            var p=verified.get(item.productId());var issue=issues.get(item.productId());var stock=stocks.get(item.productId());
            AvailabilityStatus status=issue!=null?issue:stock==null?AvailabilityStatus.VERIFICATION_UNAVAILABLE:stock.status();
            if(status==AvailabilityStatus.PRODUCT_UNAVAILABLE||status==AvailabilityStatus.UNSUPPORTED_CURRENCY)p=null;
            Boolean available=status==AvailabilityStatus.VERIFICATION_UNAVAILABLE?null:status==AvailabilityStatus.AVAILABLE;
            BigDecimal current=p==null?null:p.price(),line=current==null?null:current.multiply(BigDecimal.valueOf(item.quantity()));
            Boolean changed=current==null?null:current.compareTo(item.unitPriceSnapshot())!=0;
            if(Boolean.TRUE.equals(changed))meters.counter("cart.price.changes").increment();
            if(line==null)pricingComplete=false;else partial=partial.add(line);
            if(available==null)availabilityComplete=false;
            if(!Boolean.TRUE.equals(available))allAvailable=false;
            results.add(new CartItemResponse(item.itemId(),item.productId(),item.productName(),item.sku(),item.sellerId(),item.quantity(),
                item.unitPriceSnapshot(),current,changed,line,item.currency(),p==null?null:p.name(),p==null?null:p.sku(),status,available));
        }
        BigDecimal total=pricingComplete?partial:null;
        return new CartResponse(cart.cartId(),cart.version(),List.copyOf(results),results.size(),cart.totalQuantity(),total,total,partial,limits.currency(),allAvailable,pricingComplete,availabilityComplete);
    }
}
