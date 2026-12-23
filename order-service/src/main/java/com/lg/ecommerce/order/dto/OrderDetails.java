package com.lg.ecommerce.order.dto;
import com.lg.ecommerce.order.enums.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
public record OrderDetails(String orderNumber,OrderStatus status,PaymentStatus paymentStatus,Long sourceCartId,Long sourceCartVersion,
 List<Item> items,AddressRequest shippingAddress,BigDecimal subtotal,BigDecimal totalAmount,String currency,long totalQuantity,
 Instant reservationExpiresAt,Instant createdAt,Instant updatedAt,Instant cancelledAt){
 public record Item(Long productId,Long sellerId,String productName,String sku,int quantity,BigDecimal unitPrice,BigDecimal lineTotal,String currency){}
}
