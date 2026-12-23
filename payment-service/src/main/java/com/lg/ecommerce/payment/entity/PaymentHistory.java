package com.lg.ecommerce.payment.entity;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(name="payment_status_history")
public class PaymentHistory{
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY)public Long id;
 @Column(nullable=false,updatable=false)public Long paymentId;
 @Column(updatable=false)public Long refundId;
 @Column(updatable=false,length=24)public String previousStatus;
 @Column(nullable=false,updatable=false,length=24)public String newStatus;
 @Column(nullable=false,updatable=false,length=40)public String reasonCode;
 @Column(nullable=false,updatable=false,length=64)public String actor;
 @Column(nullable=false,updatable=false)public Instant createdAt;
 protected PaymentHistory(){}
 public PaymentHistory(long p,Long r,String prev,String next,String reason,String actor,Instant at){paymentId=p;refundId=r;previousStatus=prev;newStatus=next;reasonCode=reason;this.actor=actor;createdAt=at;}
}
