package com.lg.ecommerce.product.cache;

import com.lg.ecommerce.product.dto.request.ProductQuery;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;

public final class ProductCacheKeyGenerator {
    private ProductCacheKeyGenerator() {}

    // Limit cached query variants. All other valid queries still execute normally against MySQL.
    public static boolean eligible(ProductQuery q) {
        return q.pageable().isPaged() && q.pageable().getPageNumber() <= 2 &&
                Set.of(10, 20).contains(q.pageable().getPageSize()) &&
                q.keyword().isBlank() && q.brand().isBlank() &&
                q.minPrice() == null && q.maxPrice() == null && q.sellerId() == null;
    }

    public static String catalog(ProductQuery q) {
        // Length-prefix every element before hashing to avoid delimiter collisions.
        StringBuilder canonical = new StringBuilder();
        part(canonical, q.keyword().toLowerCase(Locale.ROOT));
        part(canonical, q.categoryId());
        part(canonical, q.brand().toLowerCase(Locale.ROOT));
        part(canonical, decimal(q.minPrice()));
        part(canonical, decimal(q.maxPrice()));
        part(canonical, q.sellerId());
        part(canonical, q.pageable().getPageNumber());
        part(canonical, q.pageable().getPageSize());
        q.pageable().getSort().forEach(order -> {
            part(canonical, order.getProperty());
            part(canonical, order.getDirection());
            part(canonical, order.isIgnoreCase());
            part(canonical, order.getNullHandling());
        });
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static Object decimal(BigDecimal value) {
        return value == null ? null : value.stripTrailingZeros().toPlainString();
    }
    private static void part(StringBuilder out, Object value) {
        if (value == null) out.append("-1:");
        else {
            String s = value.toString();
            out.append(s.length()).append(':').append(s);
        }
    }
}
