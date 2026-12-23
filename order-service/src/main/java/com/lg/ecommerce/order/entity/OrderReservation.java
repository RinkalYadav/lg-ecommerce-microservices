package com.lg.ecommerce.order.entity;
import jakarta.persistence.*;
import org.hibernate.annotations.Check;
import com.lg.ecommerce.order.enums.ReservationState;
import java.time.Instant;
@Entity @Table(name="order_reservations",uniqueConstraints={
 @UniqueConstraint(name="uk_order_res_product",columnNames={"order_id","product_id"}),
 @UniqueConstraint(name="uk_order_res_reference",columnNames="reference_id"),
 @UniqueConstraint(name="uk_order_res_external",columnNames="reservation_id")})
@Check(constraints="product_id > 0 and quantity > 0")
public class OrderReservation {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="order_id",nullable=false,updatable=false) public CustomerOrder order;
 @Column(name="product_id",nullable=false,updatable=false) public Long productId;
 @Column(name="reservation_id",length=36) public String reservationId;
 @Column(nullable=false,updatable=false) public int quantity;
 @Column(name="reference_id",nullable=false,updatable=false,length=100) public String referenceId;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) public ReservationState reservationStatus;
 public Instant expiresAt;
 @Column(nullable=false,updatable=false) public Instant createdAt;
 @Column(nullable=false) public Instant updatedAt;
 @Version @Column(nullable=false) public Long version;
 protected OrderReservation(){}
 public OrderReservation(CustomerOrder order,long productId,int quantity,String reference,Instant now){
  this.order=order;this.productId=productId;this.quantity=quantity;referenceId=reference;reservationStatus=ReservationState.INTENT;createdAt=now;updatedAt=now;
 }
}
