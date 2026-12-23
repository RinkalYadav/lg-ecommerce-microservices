package com.lg.ecommerce.order.repository;
import com.lg.ecommerce.order.entity.OrderOperation;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
public interface OperationRepository extends JpaRepository<OrderOperation,Long>{
 @EntityGraph(attributePaths="order")
 Optional<OrderOperation> findByCustomerIdAndOperationTypeAndIdempotencyKeyHash(Long customer,String type,String hash);
 Optional<OrderOperation> findByOrder_Id(Long orderId);
}
