package com.lg.ecommerce.inventory.repository;

import com.lg.ecommerce.inventory.entity.StockMovement;
import com.lg.ecommerce.inventory.enums.StockMovementType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.*;
public interface StockMovementRepository extends JpaRepository<StockMovement,Long> {
    Page<StockMovement> findByInventory_Id(long id,Pageable page);
    Page<StockMovement> findByInventory_IdAndMovementType(long id,StockMovementType type,Pageable page);
    long countByMovementType(StockMovementType type);
}
