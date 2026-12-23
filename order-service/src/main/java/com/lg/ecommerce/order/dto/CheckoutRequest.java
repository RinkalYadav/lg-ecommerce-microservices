package com.lg.ecommerce.order.dto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
public record CheckoutRequest(@NotNull @PositiveOrZero Long expectedCartVersion,
 @NotNull @DecimalMin("0.00") @Digits(integer=16,fraction=2) BigDecimal expectedTotalAmount,
 @NotBlank @Pattern(regexp="[A-Z]{3}") String currency,
 @NotNull @Valid AddressRequest shippingAddress){}
