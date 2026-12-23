package com.lg.ecommerce.payment.entity;
import jakarta.persistence.*;
import com.lg.ecommerce.payment.enums.EventStatus;
import java.time.Instant;
@Entity @Table(name="payment_webhook_events",indexes=@Index(name="idx_webhook_recovery",columnList="next_retry_at,lease_until"))
public class WebhookEvent{
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY)public Long id;
 @Column(nullable=false,unique=true,updatable=false,length=128)public String providerEventId;
 @Column(nullable=false,updatable=false,length=16)public String provider="RAZORPAY";
 @Column(nullable=false,updatable=false,length=64)public String eventType;
 @Column(nullable=false,updatable=false,length=64)public String payloadHash;
 @Column(updatable=false,length=100)public String providerOrderId;
 @Column(updatable=false,length=100)public String providerPaymentId;
 @Column(updatable=false,length=100)public String providerRefundId;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=16)public EventStatus processingStatus=EventStatus.RECEIVED;
 @Column(nullable=false,updatable=false)public Instant receivedAt;
 public Instant processedAt;
 @Column(name="next_retry_at")public Instant nextRetryAt;
 @Column(name="lease_until")public Instant leaseUntil;
 @Column(length=36)public String claimToken;
 public int retryCount;
 @Version public Long version;
 protected WebhookEvent(){}
 public WebhookEvent(String event,String type,String hash,String order,String payment,String refund,Instant now){providerEventId=event;eventType=type;payloadHash=hash;providerOrderId=order;providerPaymentId=payment;providerRefundId=refund;receivedAt=now;nextRetryAt=now;}
}
