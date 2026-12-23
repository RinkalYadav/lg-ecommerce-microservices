package com.lg.ecommerce.order.entity;
import jakarta.persistence.*;
import com.lg.ecommerce.order.enums.*;
import java.time.Instant;
@Entity @Table(name="order_status_history",indexes=@Index(name="idx_order_history",columnList="order_id,id"))
public class OrderStatusHistory {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="order_id",nullable=false,updatable=false) public CustomerOrder order;
 @Enumerated(EnumType.STRING) @Column(updatable=false,length=24) public OrderStatus previousStatus;
 @Enumerated(EnumType.STRING) @Column(nullable=false,updatable=false,length=24) public OrderStatus newStatus;
 @Column(nullable=false,updatable=false,length=48) public String reasonCode;
 @Enumerated(EnumType.STRING) @Column(nullable=false,updatable=false,length=24) public ActorType actorType;
 @Column(updatable=false) public Long actorId;
 @Column(nullable=false,updatable=false) public Instant createdAt;
 protected OrderStatusHistory(){}
 public OrderStatusHistory(CustomerOrder order,OrderStatus previous,OrderStatus next,String reason,ActorType actor,Long actorId,Instant now){
  this.order=order;previousStatus=previous;newStatus=next;reasonCode=reason;actorType=actor;this.actorId=actorId;createdAt=now;
 }
}
