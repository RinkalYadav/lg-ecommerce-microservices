package com.lg.ecommerce.cart.dto.request;

import jakarta.validation.constraints.*;
public record UpdateQuantityRequest(@NotNull @Positive Integer quantity){}
