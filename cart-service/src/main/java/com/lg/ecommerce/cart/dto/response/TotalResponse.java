package com.lg.ecommerce.cart.dto.response;

import java.math.BigDecimal;
public record TotalResponse(Long cartVersion,int distinctItemCount,long totalQuantity,BigDecimal subtotal,BigDecimal totalAmount,BigDecimal partialPricedSubtotal,
 String currency,boolean pricingComplete,boolean allItemsAvailable,boolean availabilityComplete){
    public static TotalResponse from(CartResponse c){return new TotalResponse(c.cartVersion(),c.distinctItemCount(),c.totalQuantity(),c.subtotal(),c.totalAmount(),c.partialPricedSubtotal(),c.currency(),c.pricingComplete(),c.allItemsAvailable(),c.availabilityComplete());}
}
