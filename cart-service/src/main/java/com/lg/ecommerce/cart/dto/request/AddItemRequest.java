package com.lg.ecommerce.cart.dto.request;

import jakarta.validation.constraints.*;
public record AddItemRequest(@NotNull @Positive Long productId,@NotNull @Positive Integer quantity){}
