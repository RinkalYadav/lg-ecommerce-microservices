package com.lg.ecommerce.cart.unit;

import com.lg.ecommerce.cart.client.*;
import com.lg.ecommerce.cart.config.CartLimits;
import com.lg.ecommerce.cart.enums.AvailabilityStatus;
import com.lg.ecommerce.cart.exception.CartException;
import com.lg.ecommerce.cart.service.*;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class CartPricingTest{
    private final ProductClient products=mock(ProductClient.class);
    private final InventoryClient inventory=mock(InventoryClient.class);
    private final CartPricing pricing=new CartPricing(products,inventory,new CartLimits(50,99,500,"INR",4),new SimpleMeterRegistry());
    private CartSnapshot.Item item(long id,int qty){return new CartSnapshot.Item(id,id,10L,"Snapshot","SKU",qty,new BigDecimal("100.00"),"INR");}
    private ProductDetails product(long id,String price,String currency){return new ProductDetails(id,"Current","SKU",10L,new BigDecimal(price),currency,"ACTIVE",new ProductDetails.Category(1L,"Category"));}
    @Test void bigDecimalTotalsAndPriceChanges(){
        when(products.lookup(1)).thenReturn(Optional.of(product(1,"80.10","INR")));
        when(products.lookup(2)).thenReturn(Optional.of(product(2,"30.25","INR")));
        when(inventory.batch(anyList(),eq("token"))).thenReturn(Map.of(1L,new InventoryClient.Stock(AvailabilityStatus.AVAILABLE,true),2L,new InventoryClient.Stock(AvailabilityStatus.OUT_OF_STOCK,false)));
        var c=pricing.view(new CartSnapshot(1L,1L,List.of(item(1,2),item(2,3))),"token",false);
        assertEquals(new BigDecimal("250.95"),c.totalAmount());assertTrue(c.pricingComplete());assertFalse(c.allItemsAvailable());assertTrue(c.items().get(0).priceChanged());
    }
    @Test void incompletePriceAndMixedCurrency(){
        when(products.lookup(1)).thenReturn(Optional.of(product(1,"80.10","INR")));when(products.lookup(2)).thenReturn(Optional.of(product(2,"30.25","USD")));
        when(inventory.batch(anyList(),eq("token"))).thenReturn(Map.of(1L,new InventoryClient.Stock(AvailabilityStatus.AVAILABLE,true)));
        var c=pricing.view(new CartSnapshot(1L,1L,List.of(item(1,2),item(2,3))),"token",false);
        assertNull(c.totalAmount());assertFalse(c.pricingComplete());assertEquals(new BigDecimal("160.20"),c.partialPricedSubtotal());
        assertEquals(AvailabilityStatus.UNSUPPORTED_CURRENCY,c.items().get(1).availabilityStatus());
    }
    @Test void productFailureIsDegradedOrFailClosed(){
        when(products.lookup(1)).thenThrow(CartException.unavailable("Product Service unavailable"));when(inventory.batch(anyList(),eq("token"))).thenReturn(Map.of());
        var snap=new CartSnapshot(1L,1L,List.of(item(1,1)));
        var result=pricing.view(snap,"token",false);assertNull(result.totalAmount());assertNull(result.items().get(0).available());assertFalse(result.availabilityComplete());
        assertEquals(503,assertThrows(CartException.class,()->pricing.view(snap,"token",true)).status());
    }
}
