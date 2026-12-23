package com.lg.ecommerce.order.service;
import java.math.BigDecimal;
import java.util.List;
import com.lg.ecommerce.order.dto.AddressRequest;
public record CheckoutSnapshot(long cartId,long version,List<Line> lines,BigDecimal amount,String currency,AddressRequest address){
 public record Line(long productId,long sellerId,String name,String sku,int quantity,BigDecimal price){}
}
