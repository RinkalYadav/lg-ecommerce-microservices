package com.lg.ecommerce.product.service.impl;

import com.lg.ecommerce.product.dto.request.CategoryRequest;
import com.lg.ecommerce.product.dto.response.CategoryResponse;
import com.lg.ecommerce.product.entity.Category;
import com.lg.ecommerce.product.enums.ProductStatus;
import com.lg.ecommerce.product.exception.*;
import com.lg.ecommerce.product.mapper.CatalogMapper;
import com.lg.ecommerce.product.repository.*;
import com.lg.ecommerce.product.service.CategoryService;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import com.lg.ecommerce.product.cache.CatalogRevision;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class CategoryServiceImpl implements CategoryService {
    private final CategoryRepository categories;
    private final ProductRepository products;
    private final CatalogRevision revision;

    public CategoryServiceImpl(CategoryRepository categories, ProductRepository products, CatalogRevision revision) {
        this.categories = categories;
        this.products = products;
        this.revision = revision;
    }

    @Override @Transactional @PreAuthorize("hasRole('ADMIN')")
    public CategoryResponse create(CategoryRequest request) {
        if (categories.existsByNormalizedName(Category.normalize(request.name()))) throw new DuplicateCategoryException();
        CategoryResponse result = CatalogMapper.category(categories.saveAndFlush(new Category(request.name(), request.description())));
        revision.changed();
        return result;
    }

    @Override @Transactional @PreAuthorize("hasRole('ADMIN')")
    public CategoryResponse update(Long id, CategoryRequest request) {
        Category category = locked(id);
        if (categories.existsByNormalizedNameAndIdNot(Category.normalize(request.name()), id)) throw new DuplicateCategoryException();
        category.update(request.name(), request.description());
        CategoryResponse result = CatalogMapper.category(categories.saveAndFlush(category));
        revision.changed();
        return result;
    }

    @Override @Transactional @PreAuthorize("hasRole('ADMIN')")
    public void deactivate(Long id) {
        Category category = locked(id);
        if (products.existsByCategory_IdAndStatusNot(id, ProductStatus.DELETED)) throw new CategoryInUseException();
        category.deactivate();
        categories.saveAndFlush(category);
        revision.changed();
    }

    @Override
    public CategoryResponse get(Long id) {
        return CatalogMapper.category(categories.findByIdAndActiveTrue(id).orElseThrow(CategoryNotFoundException::new));
    }

    @Override
    public List<CategoryResponse> list() {
        return categories.findAllByActiveTrueOrderByNameAscIdAsc().stream().map(CatalogMapper::category).toList();
    }

    @Override @PreAuthorize("hasRole('ADMIN')")
    public List<CategoryResponse> listAll() {
        return categories.findAll(Sort.by("name", "id")).stream().map(CatalogMapper::category).toList();
    }

    private Category locked(Long id) {
        return categories.findLockedById(id).orElseThrow(CategoryNotFoundException::new);
    }
}
