package com.lg.ecommerce.order.dto;
import com.lg.ecommerce.order.enums.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
public record OrderPage(List<Summary> content,int pageNumber,int pageSize,long totalElements,int totalPages,boolean first,boolean last){
 public record Summary(String orderNumber,OrderStatus status,PaymentStatus paymentStatus,BigDecimal totalAmount,String currency,Instant createdAt,Instant reservationExpiresAt){}
}
