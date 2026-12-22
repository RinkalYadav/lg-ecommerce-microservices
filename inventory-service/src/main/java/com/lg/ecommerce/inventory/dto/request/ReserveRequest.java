package com.lg.ecommerce.inventory.dto.request;

import jakarta.validation.constraints.*;
public record ReserveRequest(@NotNull @Positive Long productId,@NotNull @Positive Integer quantity,@NotBlank @Size(max=100) String referenceId,@NotNull @Positive Long requesterId){}
