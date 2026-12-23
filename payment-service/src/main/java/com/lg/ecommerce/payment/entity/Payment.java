package com.lg.ecommerce.payment.entity;
import jakarta.persistence.*;
import org.hibernate.annotations.Check;
import com.lg.ecommerce.payment.enums.*;
import java.math.BigDecimal;
import java.time.Instant;
@Entity @Table(name="payments",indexes={@Index(name="idx_payment_customer",columnList="customer_id,created_at,id"),@Index(name="idx_payment_recovery",columnList="next_attempt_at,lease_until")})
@Check(constraints="amount_minor > 0 and refund_committed_minor >= 0 and refunded_minor >= 0 and refunded_minor <= refund_committed_minor and refund_committed_minor <= amount_minor")
public class Payment{
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(nullable=false,unique=true,updatable=false,length=40) public String paymentNumber;
 @Column(nullable=false,updatable=false,length=64) public String orderNumber;
 @Column(unique=true,length=64) public String activeOrderNumber;
 @Column(name="customer_id",nullable=false,updatable=false) public Long customerId;
 @Column(nullable=false,precision=19,scale=2,updatable=false) public BigDecimal amount;
 @Column(name="amount_minor",nullable=false,updatable=false) public long amountMinor;
 @Column(nullable=false,length=3,updatable=false) public String currency;
 @Column(nullable=false,length=16,updatable=false) public String provider="RAZORPAY";
 @Column(unique=true,length=100) public String providerOrderId;
 @Column(unique=true,length=100) public String providerPaymentId;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=24) public PaymentStatus status=PaymentStatus.CREATED;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=24) public SettlementStatus settlementStatus=SettlementStatus.NOT_STARTED;
 @Column(name="refund_committed_minor",nullable=false) public long refundCommittedMinor;
 @Column(name="refunded_minor",nullable=false) public long refundedMinor;
 @Column(nullable=false,precision=19,scale=2) public BigDecimal refundedAmount=BigDecimal.ZERO.setScale(2);
 @Column(nullable=false,updatable=false) public Instant reservationExpiresAt;
 @Column(name="created_at",nullable=false,updatable=false) public Instant createdAt;
 @Column(nullable=false) public Instant updatedAt;
 public Instant capturedAt;
 @Column(nullable=false) public boolean providerCreationStarted;
 @Column(length=36) public String claimToken;
 @Column(name="lease_until") public Instant leaseUntil;
 @Column(name="next_attempt_at") public Instant nextAttemptAt;
 public int retries;
 @Column(length=48) public String recoveryReason;
 @Version public Long version;
 protected Payment(){}
 public Payment(String number,String order,long customer,BigDecimal amount,long minor,String currency,Instant deadline,Instant now){paymentNumber=number;orderNumber=order;activeOrderNumber=order;customerId=customer;this.amount=amount;amountMinor=minor;this.currency=currency;reservationExpiresAt=deadline;createdAt=now;updatedAt=now;nextAttemptAt=now;}
}
