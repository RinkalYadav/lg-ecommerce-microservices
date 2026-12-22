package com.lg.ecommerce.product.service;
import com.lg.ecommerce.product.dto.request.CategoryRequest;
import com.lg.ecommerce.product.dto.response.CategoryResponse;
import java.util.List;

public interface CategoryService {
    CategoryResponse create(CategoryRequest request);
    CategoryResponse update(Long id, CategoryRequest request);
    void deactivate(Long id);
    CategoryResponse get(Long id);
    List<CategoryResponse> list();
    List<CategoryResponse> listAll();
}
