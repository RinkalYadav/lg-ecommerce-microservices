package com.lg.ecommerce.cart.dto.response;

import java.math.BigDecimal;
import java.util.List;
public record CartResponse(Long cartId,Long cartVersion,List<CartItemResponse> items,int distinctItemCount,long totalQuantity,BigDecimal subtotal,
 BigDecimal totalAmount,BigDecimal partialPricedSubtotal,String currency,boolean allItemsAvailable,boolean pricingComplete,boolean availabilityComplete){}
