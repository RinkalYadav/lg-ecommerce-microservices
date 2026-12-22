package com.lg.ecommerce.product.repository;

import com.lg.ecommerce.product.entity.Product;
import com.lg.ecommerce.product.enums.ProductStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.*;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {
    boolean existsBySellerIdAndSku(Long sellerId, String sku);
    boolean existsBySellerIdAndSkuAndIdNot(Long sellerId, String sku, Long id);
    boolean existsByCategory_IdAndStatusNot(Long categoryId, ProductStatus status);

    @Override
    @EntityGraph(attributePaths = "category")
    Page<Product> findAll(Specification<Product> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = "category")
    Optional<Product> findById(Long id);
}
