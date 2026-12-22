package com.lg.ecommerce.inventory.dto.request;

import jakarta.validation.constraints.*;
public record InitializeRequest(@NotNull @Positive Long productId,@NotNull @PositiveOrZero Integer initialQuantity){}
