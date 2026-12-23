package com.lg.ecommerce.payment.entity;
import jakarta.persistence.*;
import com.lg.ecommerce.payment.enums.OperationStatus;
import java.time.Instant;
@Entity @Table(name="payment_operations",uniqueConstraints=@UniqueConstraint(name="uk_payment_operation_scope",columnNames={"actor","operation_type","key_hash"}))
public class PaymentOperation{
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY)public Long id;
 @Column(nullable=false,updatable=false,length=64)public String actor;
 @Column(name="operation_type",nullable=false,updatable=false,length=16)public String operationType;
 @Column(name="key_hash",nullable=false,updatable=false,length=64)public String keyHash;
 @Column(nullable=false,updatable=false,length=64)public String fingerprint;
 @Column(nullable=false,updatable=false)public Long paymentId;
 public Long refundId;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=16)public OperationStatus status=OperationStatus.PROCESSING;
 @Column(columnDefinition="TEXT")public String responseSnapshot;
 public Integer responseStatus;
 @Column(nullable=false,updatable=false)public Instant createdAt;
 @Column(nullable=false)public Instant updatedAt;
 @Version public Long version;
 protected PaymentOperation(){}
 public PaymentOperation(String actor,String type,String key,String fingerprint,long paymentId,Long refundId,Instant at){this.actor=actor;operationType=type;keyHash=key;this.fingerprint=fingerprint;this.paymentId=paymentId;this.refundId=refundId;createdAt=at;updatedAt=at;}
}
