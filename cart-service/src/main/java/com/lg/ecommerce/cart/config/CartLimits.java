package com.lg.ecommerce.cart.config;

import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
@Component
public record CartLimits(int maxItems,int maxQuantityPerItem,int maxTotalQuantity,String currency,int maxAddAttempts){
    public CartLimits(@Value("${cart.max-items:50}")int maxItems,@Value("${cart.max-quantity-per-item:99}")int maxQuantityPerItem,
       @Value("${cart.max-total-quantity:500}")int maxTotalQuantity,@Value("${cart.currency:INR}")String currency,@Value("${cart.max-add-attempts:4}")int maxAddAttempts){
        if(maxItems<1||maxItems>50||maxQuantityPerItem<1||maxQuantityPerItem>1000000||maxTotalQuantity<1||maxTotalQuantity>1000000||maxAddAttempts<1||maxAddAttempts>10||!"INR".equals(currency))
            throw new IllegalArgumentException("Invalid Cart Service configuration (INR only)");
        this.maxItems=maxItems;this.maxQuantityPerItem=maxQuantityPerItem;this.maxTotalQuantity=maxTotalQuantity;this.currency=currency;this.maxAddAttempts=maxAddAttempts;
    }
}
