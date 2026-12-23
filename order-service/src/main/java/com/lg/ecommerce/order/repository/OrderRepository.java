package com.lg.ecommerce.order.repository;
import com.lg.ecommerce.order.entity.CustomerOrder;
import com.lg.ecommerce.order.enums.OrderStatus;
import java.time.Instant;
import java.util.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;
public interface OrderRepository extends JpaRepository<CustomerOrder,Long>,JpaSpecificationExecutor<CustomerOrder>{
 Optional<CustomerOrder> findByOrderNumberAndCustomerId(String number,Long customer);
 Optional<CustomerOrder> findByCustomerIdAndSourceCartIdAndSourceCartVersion(Long customer,Long cart,Long version);
 Optional<CustomerOrder> findByOrderNumber(String number);
 @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select o from CustomerOrder o where o.id=:id")
 Optional<CustomerOrder> lock(@Param("id")long id);
 @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select o from CustomerOrder o where o.orderNumber=:number and o.customerId=:customer")
 Optional<CustomerOrder> lockOwned(@Param("number")String number,@Param("customer")long customer);
 @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select o from CustomerOrder o where o.orderNumber=:number")
 Optional<CustomerOrder> lockNumber(@Param("number")String number);
 @Query("select o.id from CustomerOrder o where o.workAction is not null and (o.leaseUntil is null or o.leaseUntil<=:now) and (o.nextAttemptAt is null or o.nextAttemptAt<=:now) order by o.nextAttemptAt,o.id")
 List<Long> due(@Param("now") Instant now,Pageable page);
 @Query("select o.id from CustomerOrder o where o.status=:status and o.reservationExpiresAt<=:now order by o.reservationExpiresAt,o.id")
 List<Long> expired(@Param("status")OrderStatus status,@Param("now")Instant now,Pageable page);
 @Query("select o.id from CustomerOrder o where o.status=:status and o.acceptedPaymentNumber is not null and o.cartCleanupResult is null order by o.id")
 List<Long> dueCleanup(@Param("status") OrderStatus status,Pageable page);
 long countByStatus(OrderStatus status);
}
