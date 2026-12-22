package com.lg.ecommerce.cart.service;

import com.lg.ecommerce.cart.config.CartLimits;
import com.lg.ecommerce.cart.exception.CartException;
import org.springframework.stereotype.Component;
@Component
public class CartRules {
    private final CartLimits limits;
    public CartRules(CartLimits limits){this.limits=limits;}
    public static void positive(long id){if(id<1)throw CartException.bad("Invalid identifier");}
    public void quantity(long quantity){if(quantity<1)throw CartException.bad("Quantity must be positive");if(quantity>limits.maxQuantityPerItem())throw CartException.conflict("Cart item quantity limit exceeded");}
    public int proposed(CartSnapshot cart,long productId,int qty,boolean addition){
        quantity(qty);int old=cart.byProduct(productId).map(CartSnapshot.Item::quantity).orElse(0);
        long proposed=addition?(long)old+qty:qty;
        quantity(proposed);
        if(old==0&&cart.items().size()>=limits.maxItems())throw CartException.conflict("Cart distinct item limit exceeded");
        if(cart.totalQuantity()-old+proposed>limits.maxTotalQuantity())throw CartException.conflict("Cart total quantity limit exceeded");
        return (int)proposed;
    }
    public boolean withinLimits(CartSnapshot cart){
        return cart.items().size()<=limits.maxItems()&&cart.totalQuantity()<=limits.maxTotalQuantity()&&cart.items().stream().allMatch(i->i.quantity()>0&&i.quantity()<=limits.maxQuantityPerItem());
    }
}
