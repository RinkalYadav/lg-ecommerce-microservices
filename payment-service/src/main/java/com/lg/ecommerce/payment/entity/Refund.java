package com.lg.ecommerce.payment.entity;
import jakarta.persistence.*;
import org.hibernate.annotations.Check;
import com.lg.ecommerce.payment.enums.RefundStatus;
import java.math.BigDecimal;
import java.time.Instant;
@Entity @Table(name="refunds",indexes=@Index(name="idx_refund_recovery",columnList="next_attempt_at,lease_until"))
@Check(constraints="amount_minor > 0")
public class Refund{
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(nullable=false,unique=true,updatable=false,length=40)public String refundNumber;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="payment_id",nullable=false,updatable=false) public Payment payment;
 @Column(nullable=false,precision=19,scale=2,updatable=false)public BigDecimal amount;
 @Column(name="amount_minor",nullable=false,updatable=false) public long amountMinor;
 @Column(nullable=false,updatable=false,length=3)public String currency;
 @Column(nullable=false,updatable=false,length=40)public String reasonCode;
 @Column(nullable=false,updatable=false,length=64)public String requestedBy;
 @Column(unique=true,length=100)public String providerRefundId;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=24)public RefundStatus status=RefundStatus.REQUESTED;
 @Column(nullable=false) public boolean providerCreationStarted;
 @Column(nullable=false) public boolean orderNotified;
 @Column(nullable=false,updatable=false)public Instant createdAt;
 @Column(nullable=false)public Instant updatedAt;
 public Instant completedAt;
 @Column(length=36)public String claimToken;
 @Column(name="lease_until")public Instant leaseUntil;
 @Column(name="next_attempt_at")public Instant nextAttemptAt;
 public int retries;
 @Version public Long version;
 protected Refund(){}
 public Refund(String n,Payment p,long minor,String reason,String actor,Instant now){refundNumber=n;payment=p;amountMinor=minor;amount=BigDecimal.valueOf(minor,2);currency=p.currency;reasonCode=reason;requestedBy=actor;createdAt=now;updatedAt=now;nextAttemptAt=now;}
}
