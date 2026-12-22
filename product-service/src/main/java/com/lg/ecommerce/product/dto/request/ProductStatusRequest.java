package com.lg.ecommerce.product.dto.request;
import com.lg.ecommerce.product.enums.ProductStatus;
import jakarta.validation.constraints.NotNull;
import io.swagger.v3.oas.annotations.media.Schema;

public record ProductStatusRequest(@NotNull
    @Schema(allowableValues={"ACTIVE", "INACTIVE"}, example="INACTIVE") ProductStatus status) {}
