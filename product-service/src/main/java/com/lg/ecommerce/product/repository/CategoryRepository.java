package com.lg.ecommerce.product.repository;

import com.lg.ecommerce.product.entity.Category;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, Long> {
    List<Category> findAllByActiveTrueOrderByNameAscIdAsc();
    Optional<Category> findByIdAndActiveTrue(Long id);
    boolean existsByNormalizedName(String name);
    boolean existsByNormalizedNameAndIdNot(String name, Long id);

    // Serialize category deactivation with create/assignment to that category.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Category c where c.id = :id")
    Optional<Category> findLockedById(@Param("id") Long id);
}
