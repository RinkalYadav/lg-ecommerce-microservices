package com.lg.ecommerce.inventory.dto.request;

import jakarta.validation.constraints.*;
public record AvailabilityItem(@NotNull @Positive Long productId,@NotNull @Positive Integer quantity){}
