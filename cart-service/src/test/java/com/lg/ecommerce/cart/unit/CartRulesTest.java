package com.lg.ecommerce.cart.unit;

import com.lg.ecommerce.cart.service.*;
import com.lg.ecommerce.cart.config.CartLimits;
import com.lg.ecommerce.cart.exception.CartException;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class CartRulesTest{
    private final CartRules rules=new CartRules(new CartLimits(2,10,12,"INR",4));
    private CartSnapshot.Item item(long id,int qty){return new CartSnapshot.Item(id,id,10L,"LG","SKU",qty,new BigDecimal("10.20"),"INR");}
    @Test void addsAndAbsoluteQuantity(){
        var cart=new CartSnapshot(1L,1L,List.of(item(1,3)));
        assertEquals(5,rules.proposed(cart,1,2,true));assertEquals(2,rules.proposed(cart,1,2,false));
    }
    @Test void limitsAndOverflow(){
        var cart=new CartSnapshot(1L,1L,List.of(item(1,9),item(2,2)));
        assertEquals(409,assertThrows(CartException.class,()->rules.proposed(cart,3,1,true)).status());
        assertEquals(409,assertThrows(CartException.class,()->rules.proposed(cart,1,Integer.MAX_VALUE,true)).status());
        assertEquals(409,assertThrows(CartException.class,()->rules.proposed(cart,2,3,true)).status());
        assertEquals(400,assertThrows(CartException.class,()->rules.quantity(0)).status());
    }
}
