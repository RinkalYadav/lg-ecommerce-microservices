package com.lg.ecommerce.cart.dto.response;

import java.math.BigDecimal;
public record ItemMutationResponse(Long itemId,Long productId,String productName,Long sellerId,int quantity,BigDecimal unitPriceSnapshot,
 BigDecimal lineTotal,String currency,boolean available,Long cartVersion){}
