package com.lg.ecommerce.cart.repository;

import com.lg.ecommerce.cart.entity.Cart;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
public interface CartRepository extends JpaRepository<Cart,Long>{
    Optional<Cart> findByCustomerId(long customerId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name="jakarta.persistence.lock.timeout",value="5000"))
    @Query("select c from Cart c where c.customerId=:customerId")
    Optional<Cart> lockCustomer(@Param("customerId") long customerId);
}
