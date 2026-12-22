package com.lg.ecommerce.product.dto.request;

import com.lg.ecommerce.product.exception.*;
import org.springframework.data.domain.*;
import org.springframework.util.MultiValueMap;
import java.math.BigDecimal;
import java.util.Set;

public record ProductQuery(String keyword, Long categoryId, String brand,
                           BigDecimal minPrice, BigDecimal maxPrice, Long sellerId,
                           Pageable pageable) {

    private static final Set<String> PARAMETERS = Set.of("keyword", "categoryId", "brand",
            "minPrice", "maxPrice", "sellerId", "page", "size", "sortBy", "sortDir");
    private static final Set<String> SORTS = Set.of("id", "name", "price", "brand", "createdAt", "updatedAt");

    public static ProductQuery parse(MultiValueMap<String, String> params) {
        for (var entry : params.entrySet()) {
            if (!PARAMETERS.contains(entry.getKey()) || entry.getValue().size() != 1) {
                throw new InvalidQueryException("Unsupported or repeated query parameter");
            }
        }
        try {
            int page = Integer.parseInt(value(params, "page", "0"));
            int size = Integer.parseInt(value(params, "size", "10"));
            if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
                throw new InvalidQueryException("Invalid page or size");
            }
            String sortBy = value(params, "sortBy", "createdAt");
            String sortDir = value(params, "sortDir", "desc");
            if (!SORTS.contains(sortBy) || !Set.of("asc", "desc").contains(sortDir)) {
                throw new InvalidQueryException("Unsupported sort field or direction");
            }
            Sort.Direction direction = Sort.Direction.fromString(sortDir);
            Sort sort = Sort.by(direction, sortBy);
            if (!sortBy.equals("id")) sort = sort.and(Sort.by(direction, "id"));

            String keyword = value(params, "keyword", "").strip();
            String brand = value(params, "brand", "").strip();
            if (keyword.length() > 200 || brand.length() > 100) {
                throw new InvalidQueryException("Keyword or brand is too long");
            }
            Long category = positiveId(params.getFirst("categoryId"));
            Long seller = positiveId(params.getFirst("sellerId"));
            BigDecimal min = price(params.getFirst("minPrice"));
            BigDecimal max = price(params.getFirst("maxPrice"));
            if (min != null && max != null && min.compareTo(max) > 0) {
                throw new InvalidPriceRangeException();
            }
            return new ProductQuery(keyword, category, brand, min, max, seller,
                    PageRequest.of(page, size, sort));
        } catch (NumberFormatException ex) {
            throw new InvalidQueryException("Invalid numeric query parameter");
        }
    }

    private static String value(MultiValueMap<String, String> params, String key, String fallback) {
        String value = params.getFirst(key);
        return value == null ? fallback : value;
    }

    private static Long positiveId(String value) {
        if (value == null) return null;
        long number = Long.parseLong(value);
        if (number <= 0) throw new InvalidQueryException("Identifiers must be positive");
        return number;
    }

    private static BigDecimal price(String value) {
        if (value == null) return null;
        // Bound the input and reject exponents before constructing BigDecimal.
        if (!value.matches("[0-9]{1,10}([.][0-9]{1,2})?")) throw new InvalidPriceRangeException();
        return new BigDecimal(value);
    }
}
