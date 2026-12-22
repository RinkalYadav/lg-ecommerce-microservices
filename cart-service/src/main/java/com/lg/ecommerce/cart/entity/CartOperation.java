package com.lg.ecommerce.cart.entity;

import jakarta.persistence.*;
import com.lg.ecommerce.cart.enums.OperationType;
import java.time.LocalDateTime;
@Entity
@Table(name="cart_operations",uniqueConstraints=@UniqueConstraint(name="uk_cart_operation",columnNames={"customer_id","operation_type","key_hash"}))
public class CartOperation {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="customer_id",nullable=false,updatable=false) private Long customerId;
    @Enumerated(EnumType.STRING) @Column(name="operation_type",nullable=false,length=16) private OperationType operationType;
    @Column(name="key_hash",nullable=false,length=64) private String keyHash;
    @Column(nullable=false,length=64) private String requestFingerprint;
    @Column(nullable=false) private int responseStatus;
    @Column(name="response_snapshot",nullable=false,columnDefinition="TEXT") private String responseSnapshot="";
    @Column(nullable=false,updatable=false) private LocalDateTime createdAt;
    protected CartOperation(){}
    public CartOperation(long customerId,OperationType operationType,String hash,String fingerprint,LocalDateTime now){
        this.customerId=customerId;this.operationType=operationType;this.keyHash=hash;this.requestFingerprint=fingerprint;createdAt=now;
    }
    public void complete(int status,String snapshot){responseStatus=status;responseSnapshot=snapshot;}
    public int getResponseStatus(){return responseStatus;}
    public String getResponseSnapshot(){return responseSnapshot;}
    public String getRequestFingerprint(){return requestFingerprint;}
}
