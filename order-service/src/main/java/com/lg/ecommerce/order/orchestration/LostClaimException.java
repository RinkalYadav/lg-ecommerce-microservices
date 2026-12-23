package com.lg.ecommerce.order.orchestration;
public final class LostClaimException extends RuntimeException {
 public LostClaimException(){super("Order processing claim changed");}
}
