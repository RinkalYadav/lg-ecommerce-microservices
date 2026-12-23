package com.lg.ecommerce.order.entity;
import jakarta.persistence.*;
import com.lg.ecommerce.order.enums.OperationStatus;
import java.time.Instant;
@Entity @Table(name="order_operations",uniqueConstraints=@UniqueConstraint(name="uk_order_operation_key",columnNames={"customer_id","operation_type","idempotency_key_hash"}))
public class OrderOperation {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(name="customer_id",nullable=false,updatable=false) public Long customerId;
 @Column(name="operation_type",nullable=false,updatable=false,length=20) public String operationType="CHECKOUT";
 @Column(name="idempotency_key_hash",nullable=false,updatable=false,length=64) public String idempotencyKeyHash;
 @Column(nullable=false,updatable=false,length=64) public String requestFingerprint;
 @OneToOne(fetch=FetchType.EAGER,optional=false) @JoinColumn(name="order_id",unique=true,nullable=false,updatable=false) public CustomerOrder order;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) public OperationStatus operationStatus=OperationStatus.PROCESSING;
 public Integer responseStatus;
 @Column(columnDefinition="TEXT") public String responseSnapshot;
 @Column(nullable=false,updatable=false) public Instant createdAt;
 @Column(nullable=false) public Instant updatedAt;
 @Version @Column(nullable=false) public Long version;
 protected OrderOperation(){}
 public OrderOperation(CustomerOrder order,String hash,String fingerprint,Instant now){this.order=order;customerId=order.customerId;idempotencyKeyHash=hash;requestFingerprint=fingerprint;createdAt=now;updatedAt=now;}
}
