package com.lg.ecommerce.product.service;
import com.lg.ecommerce.product.dto.request.*;
import com.lg.ecommerce.product.dto.response.*;
import com.lg.ecommerce.product.enums.ProductStatus;

public interface ProductService {
    ProductResponse create(ProductRequest request);
    ProductResponse update(Long id, ProductRequest request);
    ProductResponse changeStatus(Long id, ProductStatus status);
    void delete(Long id);
    ProductResponse get(Long id);
    PageResponse<ProductResponse> list(ProductQuery query);
    PageResponse<ProductResponse> mine(ProductQuery query);
    PageResponse<ProductResponse> all(ProductQuery query);
}
