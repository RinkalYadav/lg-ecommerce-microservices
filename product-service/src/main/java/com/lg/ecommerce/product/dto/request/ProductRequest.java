package com.lg.ecommerce.product.dto.request;

import jakarta.validation.constraints.*;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

public record ProductRequest(
        @NotBlank @Size(min = 2, max = 200) @Schema(example = "LG Smart TV 55 Inch") String name,
        @NotBlank @Size(max = 5000) @Schema(example = "4K Ultra HD Smart LED Television") String description,
        @NotBlank @Size(min = 3, max = 50) @Pattern(regexp = "[A-Za-z0-9_-]+") @Schema(example = "LG-TV-55-001") String sku,
        @NotBlank @Size(max = 100) @Schema(example = "LG") String brand,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 10, fraction = 2) @Schema(example = "45999.00") BigDecimal price,
        @NotNull @Positive @Schema(example = "1") Long categoryId,
        @Size(max = 2048) @Schema(example = "https://example.com/lg-tv.jpg") String imageUrl) {

    public ProductRequest {
        if (name != null) name = name.strip();
        if (description != null) description = description.strip();
        if (sku != null) sku = sku.strip();
        if (brand != null) brand = brand.strip();
        if (imageUrl != null) imageUrl = imageUrl.strip();
    }
}
