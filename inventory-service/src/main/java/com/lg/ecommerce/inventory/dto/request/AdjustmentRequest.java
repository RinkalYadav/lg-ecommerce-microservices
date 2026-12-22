package com.lg.ecommerce.inventory.dto.request;

import jakarta.validation.constraints.*;
public record AdjustmentRequest(@NotNull @Positive Integer quantity,@NotBlank @Size(max=500) String reason){}
