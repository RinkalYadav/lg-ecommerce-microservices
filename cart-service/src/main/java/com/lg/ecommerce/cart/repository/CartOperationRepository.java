package com.lg.ecommerce.cart.repository;

import com.lg.ecommerce.cart.entity.CartOperation;
import com.lg.ecommerce.cart.enums.OperationType;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
public interface CartOperationRepository extends JpaRepository<CartOperation,Long>{
    Optional<CartOperation> findByCustomerIdAndOperationTypeAndKeyHash(long customerId,OperationType type,String hash);
}
