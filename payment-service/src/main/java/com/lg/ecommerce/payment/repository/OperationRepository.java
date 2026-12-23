package com.lg.ecommerce.payment.repository;
import com.lg.ecommerce.payment.entity.PaymentOperation;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
public interface OperationRepository extends JpaRepository<PaymentOperation,Long>{
 Optional<PaymentOperation> findByActorAndOperationTypeAndKeyHash(String actor,String type,String key);
 Optional<PaymentOperation> findByPaymentIdAndOperationType(long id,String type);
 Optional<PaymentOperation> findByRefundId(long id);
}
