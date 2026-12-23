package com.lg.ecommerce.payment.repository;
import com.lg.ecommerce.payment.entity.PaymentHistory;
import org.springframework.data.jpa.repository.JpaRepository;
public interface HistoryRepository extends JpaRepository<PaymentHistory,Long>{}
