package com.lg.ecommerce.inventory.repository;

import com.lg.ecommerce.inventory.entity.InventoryOperation;
import com.lg.ecommerce.inventory.enums.OperationType;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
public interface InventoryOperationRepository extends JpaRepository<InventoryOperation,Long>{
    Optional<InventoryOperation> findByRequesterIdentityAndOperationTypeAndKeyHash(String actor,OperationType type,String hash);
}
