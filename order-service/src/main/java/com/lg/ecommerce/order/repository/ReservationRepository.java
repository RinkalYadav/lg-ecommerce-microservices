package com.lg.ecommerce.order.repository;
import com.lg.ecommerce.order.entity.OrderReservation;
import org.springframework.data.jpa.repository.JpaRepository;
public interface ReservationRepository extends JpaRepository<OrderReservation,Long>{}
