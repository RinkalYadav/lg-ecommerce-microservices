package com.lg.ecommerce.inventory.repository;

import com.lg.ecommerce.inventory.entity.Inventory;
import jakarta.persistence.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.*;
import org.springframework.data.jpa.repository.Query;
public interface InventoryRepository extends JpaRepository<Inventory,Long>, JpaSpecificationExecutor<Inventory> {
    Optional<Inventory> findByProductId(long productId);
    List<Inventory> findByProductIdIn(Collection<Long> ids);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name="jakarta.persistence.lock.timeout",value="5000"))
    @Query("select i from Inventory i where i.productId=:productId")
    Optional<Inventory> lockProduct(@Param("productId") long productId);
}
