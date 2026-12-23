package com.lg.ecommerce.order.dto;
import com.lg.ecommerce.order.enums.*;
import java.math.BigDecimal;
import java.time.Instant;
public record CheckoutReply(String orderNumber,OrderStatus status,PaymentStatus paymentStatus,
 BigDecimal totalAmount,String currency,long totalQuantity,Instant reservationExpiresAt,String message){}
