package com.lg.ecommerce.inventory.entity;

import jakarta.persistence.*;
import com.lg.ecommerce.inventory.enums.OperationType;
import java.time.LocalDateTime;

@Entity
@Table(name="inventory_operations",uniqueConstraints=@UniqueConstraint(name="uk_inventory_operation",columnNames={"requester_identity","operation_type","key_hash"}))
public class InventoryOperation {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Enumerated(EnumType.STRING) @Column(name="operation_type",nullable=false,length=20) private OperationType operationType;
    @Column(name="requester_identity",nullable=false,length=100) private String requesterIdentity;
    @Column(name="key_hash",nullable=false,length=64) private String keyHash;
    @Column(nullable=false,length=64) private String requestFingerprint;
    @Column(nullable=false) private int resultStatus;
    @Column(nullable = false, columnDefinition = "TEXT")
    private String responseSnapshot;
    @Column(nullable=false) private LocalDateTime createdAt;
    protected InventoryOperation(){}
    public InventoryOperation(OperationType type,String actor,String hash,String fingerprint,LocalDateTime now) {
        operationType=type; requesterIdentity=actor; keyHash=hash; requestFingerprint=fingerprint; createdAt=now; responseSnapshot="";
    }
    public void complete(int status,String snapshot){resultStatus=status; responseSnapshot=snapshot;}
    public String getRequestFingerprint(){return requestFingerprint;}
    public int getResultStatus(){return resultStatus;}
    public String getResponseSnapshot(){return responseSnapshot;}
}
