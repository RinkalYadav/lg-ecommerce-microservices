package com.lg.ecommerce.product.dto.response;
import java.time.LocalDateTime;
@io.swagger.v3.oas.annotations.media.Schema(example = """
        {"id":1,"name":"Electronics","description":"Electronic devices and accessories","active":true,"createdAt":"2026-12-22T10:00:00","updatedAt":"2026-12-22T10:00:00"}
        """)
public record CategoryResponse(Long id, String name, String description, boolean active,
                               LocalDateTime createdAt, LocalDateTime updatedAt) {}
