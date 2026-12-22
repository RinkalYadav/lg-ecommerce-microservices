package com.lg.ecommerce.product.specification;

import com.lg.ecommerce.product.dto.request.ProductQuery;
import com.lg.ecommerce.product.entity.Product;
import com.lg.ecommerce.product.enums.ProductStatus;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ProductSpecifications {
    private ProductSpecifications() {}

    public enum Visibility { PUBLIC, SELLER, ADMIN }

    public static Specification<Product> matching(ProductQuery q, Visibility visibility, Long authenticatedSeller) {
        return (root, query, cb) -> {
            List<Predicate> filters = new ArrayList<>();
            if (visibility == Visibility.PUBLIC) {
                filters.add(cb.equal(root.get("status"), ProductStatus.ACTIVE));
                filters.add(cb.isTrue(root.get("category").get("active")));
            } else if (visibility == Visibility.SELLER) {
                filters.add(cb.equal(root.get("sellerId"), authenticatedSeller));
                filters.add(cb.notEqual(root.get("status"), ProductStatus.DELETED));
            }
            if (q.categoryId() != null) filters.add(cb.equal(root.get("category").get("id"), q.categoryId()));
            if (q.sellerId() != null) filters.add(cb.equal(root.get("sellerId"), q.sellerId()));
            if (!q.brand().isBlank()) filters.add(cb.equal(cb.lower(root.get("brand")), q.brand().toLowerCase(Locale.ROOT)));
            if (q.minPrice() != null) filters.add(cb.greaterThanOrEqualTo(root.<BigDecimal>get("price"), q.minPrice()));
            if (q.maxPrice() != null) filters.add(cb.lessThanOrEqualTo(root.<BigDecimal>get("price"), q.maxPrice()));
            if (!q.keyword().isBlank()) {
                // Escape the escape character itself, then SQL wildcards.
                String pattern = "%" + q.keyword().toLowerCase(Locale.ROOT)
                        .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
                filters.add(cb.or(
                        cb.like(cb.lower(root.<String>get("name")), pattern, '!'),
                        cb.like(cb.lower(root.<String>get("description")), pattern, '!'),
                        cb.like(cb.lower(root.<String>get("brand")), pattern, '!'),
                        cb.like(cb.lower(root.<String>get("sku")), pattern, '!')));
            }
            return cb.and(filters.toArray(Predicate[]::new));
        };
    }
}
