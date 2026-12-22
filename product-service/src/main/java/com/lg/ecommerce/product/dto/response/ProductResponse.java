package com.lg.ecommerce.product.dto.response;
import java.time.LocalDateTime;
import java.math.BigDecimal;
import com.lg.ecommerce.product.enums.ProductStatus;

@io.swagger.v3.oas.annotations.media.Schema(example = """
        {"id":101,"name":"LG Smart TV 55 Inch","description":"4K Ultra HD Smart LED Television","sku":"LG-TV-55-001","brand":"LG","price":45999.00,"currency":"INR","category":{"id":1,"name":"Electronics"},"sellerId":10,"imageUrl":"https://example.com/lg-tv.jpg","status":"ACTIVE","createdAt":"2026-12-22T10:00:00","updatedAt":"2026-12-22T10:00:00"}
        """)
public record ProductResponse(Long id, String name, String description, String sku, String brand,
                              BigDecimal price, String currency, CategorySummary category,
                              Long sellerId, String imageUrl, ProductStatus status,
                              LocalDateTime createdAt, LocalDateTime updatedAt) {
    public record CategorySummary(Long id, String name) {}
}
