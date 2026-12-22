package com.lg.ecommerce.cart.dto.response;

import java.util.List;
import com.lg.ecommerce.cart.enums.AvailabilityStatus;
public record ValidationResponse(boolean valid,Long cartVersion,boolean allItemsAvailable,boolean pricingComplete,boolean availabilityComplete,
 boolean priceChangesDetected,List<Item> items,String message){
    public record Item(Long productId,int requestedQuantity,Boolean available,AvailabilityStatus status){}
}
