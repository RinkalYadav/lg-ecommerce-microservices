package com.lg.ecommerce.cart.dto.response;

import java.math.BigDecimal;
import com.lg.ecommerce.cart.enums.AvailabilityStatus;
public record CartItemResponse(Long itemId,Long productId,String productName,String sku,Long sellerId,int quantity,
 BigDecimal unitPriceSnapshot,BigDecimal currentUnitPrice,Boolean priceChanged,BigDecimal lineTotal,String currency,
 String currentProductName,String currentSku,AvailabilityStatus availabilityStatus,Boolean available){}
