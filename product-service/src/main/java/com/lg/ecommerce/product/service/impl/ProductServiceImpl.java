package com.lg.ecommerce.product.service.impl;

import com.lg.ecommerce.product.dto.request.*;
import com.lg.ecommerce.product.dto.response.*;
import com.lg.ecommerce.product.entity.*;
import com.lg.ecommerce.product.enums.ProductStatus;
import com.lg.ecommerce.product.exception.*;
import com.lg.ecommerce.product.mapper.CatalogMapper;
import com.lg.ecommerce.product.repository.*;
import com.lg.ecommerce.product.security.*;
import com.lg.ecommerce.product.service.ProductService;
import com.lg.ecommerce.product.specification.ProductSpecifications;
import com.lg.ecommerce.product.specification.ProductSpecifications.Visibility;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import com.lg.ecommerce.product.cache.CatalogRevision;
import org.springframework.transaction.annotation.Transactional;
import java.net.URI;

@Service
@Transactional(readOnly = true)
public class ProductServiceImpl implements ProductService {
    private final ProductRepository products;
    private final CatalogRevision revision;
    private final CategoryRepository categories;

    public ProductServiceImpl(ProductRepository products, CategoryRepository categories, CatalogRevision revision) {
        this.products = products;
        this.revision = revision;
        this.categories = categories;
    }

    @Override @Transactional @PreAuthorize("hasRole('SELLER')")
    public ProductResponse create(ProductRequest r) {
        Long seller = AuthenticatedAccount.require().id();
        Category category = activeCategory(r.categoryId());
        validateImage(r.imageUrl());
        String sku = Product.normalizeSku(r.sku());
        if (products.existsBySellerIdAndSku(seller, sku)) throw new DuplicateSkuException();
        Product product = new Product(seller, r.name(), r.description(), sku, r.brand(), r.price(), category, r.imageUrl());
        ProductResponse result = CatalogMapper.product(products.saveAndFlush(product));
        revision.changed();
        return result;
    }

    @Override @Transactional @PreAuthorize("hasRole('SELLER')")
    public ProductResponse update(Long id, ProductRequest r) {
        Product product = existing(id);
        verifyOwnership(product, false);
        requireNotDeleted(product);
        Category category = activeCategory(r.categoryId());
        validateImage(r.imageUrl());
        String sku = Product.normalizeSku(r.sku());
        if (products.existsBySellerIdAndSkuAndIdNot(product.getSellerId(), sku, id)) throw new DuplicateSkuException();
        product.update(r.name(), r.description(), sku, r.brand(), r.price(), category, r.imageUrl());
        ProductResponse result = CatalogMapper.product(products.saveAndFlush(product));
        revision.changed();
        return result;
    }

    @Override @Transactional @PreAuthorize("hasAnyRole('SELLER','ADMIN')")
    public ProductResponse changeStatus(Long id, ProductStatus status) {
        Product product = existing(id);
        verifyOwnership(product, true);
        requireNotDeleted(product);
        if (status != ProductStatus.ACTIVE && status != ProductStatus.INACTIVE) throw new InvalidProductStatusException();
        if (status == ProductStatus.ACTIVE) activeCategory(product.getCategory().getId());
        product.changeStatus(status);
        ProductResponse result = CatalogMapper.product(products.saveAndFlush(product));
        revision.changed();
        return result;
    }

    @Override @Transactional @PreAuthorize("hasAnyRole('SELLER','ADMIN')")
    public void delete(Long id) {
        Product product = existing(id);
        verifyOwnership(product, true);
        requireNotDeleted(product);
        product.changeStatus(ProductStatus.DELETED);
        products.saveAndFlush(product);
        revision.changed();
    }

    @Override
    public ProductResponse get(Long id) {
        Product product = existing(id);
        if (product.getStatus() != ProductStatus.ACTIVE || !product.getCategory().isActive()) throw new ProductNotFoundException();
        return CatalogMapper.product(product);
    }

    @Override
    public PageResponse<ProductResponse> list(ProductQuery query) {
        return read(query, Visibility.PUBLIC, null);
    }

    @Override @PreAuthorize("hasRole('SELLER')")
    public PageResponse<ProductResponse> mine(ProductQuery query) {
        return read(query, Visibility.SELLER, AuthenticatedAccount.require().id());
    }

    @Override @PreAuthorize("hasRole('ADMIN')")
    public PageResponse<ProductResponse> all(ProductQuery query) {
        return read(query, Visibility.ADMIN, null);
    }

    private PageResponse<ProductResponse> read(ProductQuery q, Visibility visibility, Long seller) {
        return PageResponse.from(products.findAll(ProductSpecifications.matching(q, visibility, seller), q.pageable()).map(CatalogMapper::product));
    }

    private Product existing(Long id) {
        return products.findById(id).orElseThrow(ProductNotFoundException::new);
    }

    private void verifyOwnership(Product product, boolean adminAllowed) {
        CurrentAccount account = AuthenticatedAccount.require();
        if (adminAllowed && account.role().equals("ADMIN")) return;
        if (!account.role().equals("SELLER") || !product.getSellerId().equals(account.id())) {
            throw new ProductOwnershipException();
        }
    }

    private void requireNotDeleted(Product product) {
        if (product.getStatus() == ProductStatus.DELETED) throw new ProductNotFoundException();
    }

    private Category activeCategory(Long id) {
        Category category = categories.findLockedById(id).orElseThrow(CategoryNotFoundException::new);
        if (!category.isActive()) throw new InactiveCategoryException();
        return category;
    }

    private void validateImage(String image) {
        if (image == null) return;
        try {
            URI uri = URI.create(image);
            if (uri.getHost() == null || uri.getUserInfo() != null ||
                    !("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException ex) {
            throw new InvalidQueryException("Image URL must be a valid HTTP or HTTPS URL");
        }
    }
}
