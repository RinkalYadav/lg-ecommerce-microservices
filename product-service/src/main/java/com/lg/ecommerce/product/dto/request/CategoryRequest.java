package com.lg.ecommerce.product.dto.request;

import jakarta.validation.constraints.*;
import io.swagger.v3.oas.annotations.media.Schema;

public record CategoryRequest(
        @NotBlank @Size(min = 2, max = 100) @Schema(example = "Electronics") String name,
        @Size(max = 1000) @Schema(example = "Electronic devices and accessories") String description) {

    public CategoryRequest {
        if (name != null) name = name.strip();
        if (description != null) description = description.strip();
    }
}
