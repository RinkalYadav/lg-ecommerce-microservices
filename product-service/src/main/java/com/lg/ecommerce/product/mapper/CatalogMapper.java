package com.lg.ecommerce.product.mapper;
import com.lg.ecommerce.product.entity.*;
import com.lg.ecommerce.product.dto.response.*;

public final class CatalogMapper {
    private CatalogMapper() {}
    public static CategoryResponse category(Category c) {
        return new CategoryResponse(c.getId(), c.getName(), c.getDescription(),
                c.isActive(), c.getCreatedAt(), c.getUpdatedAt());
    }
    public static ProductResponse product(Product p) {
        return new ProductResponse(p.getId(), p.getName(), p.getDescription(), p.getSku(),
                p.getBrand(), p.getPrice(), p.getCurrency(),
                new ProductResponse.CategorySummary(p.getCategory().getId(), p.getCategory().getName()),
                p.getSellerId(), p.getImageUrl(), p.getStatus(), p.getCreatedAt(), p.getUpdatedAt());
    }
}
