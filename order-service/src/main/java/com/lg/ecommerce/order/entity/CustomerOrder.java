package com.lg.ecommerce.order.entity;
import jakarta.persistence.*;
import org.hibernate.annotations.Check;
import com.lg.ecommerce.order.enums.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
@Entity @Table(name="orders",uniqueConstraints={
 @UniqueConstraint(name="uk_order_number",columnNames="order_number"),
 @UniqueConstraint(name="uk_order_cart_snapshot",columnNames={"customer_id","source_cart_id","source_cart_version"})},
 indexes={@Index(name="idx_order_customer_date",columnList="customer_id,created_at,id"),
 @Index(name="idx_order_expiry",columnList="status,reservation_expires_at"),
 @Index(name="idx_order_recovery",columnList="work_action,next_attempt_at,lease_until")})
@Check(constraints="customer_id > 0 and source_cart_id > 0 and source_cart_version >= 0 and subtotal >= 0 and total_amount >= 0 and currency = 'INR'")
public class CustomerOrder {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(name="order_number",nullable=false,updatable=false,length=64) public String orderNumber;
 @Column(name="customer_id",nullable=false,updatable=false) public Long customerId;
 @Column(name="source_cart_id",nullable=false,updatable=false) public Long sourceCartId;
 @Column(name="source_cart_version",nullable=false,updatable=false) public Long sourceCartVersion;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=24) public OrderStatus status;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=16) public PaymentStatus paymentStatus;
 @Column(nullable=false,precision=18,scale=2,updatable=false) public BigDecimal subtotal;
 @Column(name="total_amount",nullable=false,precision=18,scale=2,updatable=false) public BigDecimal totalAmount;
 @Column(nullable=false,length=3,updatable=false) public String currency;
 @Embedded public DeliveryAddress shippingAddress;
 @Column(name="reservation_expires_at") public Instant reservationExpiresAt;
 @Version @Column(nullable=false) public Long version;
 @Column(name="created_at",nullable=false,updatable=false) public Instant createdAt;
 @Column(nullable=false) public Instant updatedAt;
 public Instant cancelledAt;
 @Column(length=64,unique=true) public String acceptedPaymentNumber;
 @Column(length=16) public String cartCleanupResult;
 @Column(precision=18,scale=2) public BigDecimal verifiedRefundAmount;
 @Enumerated(EnumType.STRING) @Column(name="work_action",length=20) public WorkAction workAction;
 @Column(length=36) public String claimToken;
 @Column(name="lease_until") public Instant leaseUntil;
 @Column(name="next_attempt_at") public Instant nextAttemptAt;
 @Column(nullable=false) public int retries;
 @Column(length=40) public String failureCode;
 @OneToMany(mappedBy="order",cascade=CascadeType.ALL,orphanRemoval=true) @OrderBy("productId ASC") public List<OrderItem> items=new ArrayList<>();
 @OneToMany(mappedBy="order",cascade=CascadeType.ALL,orphanRemoval=true) @OrderBy("productId ASC") public List<OrderReservation> reservations=new ArrayList<>();
 @OneToMany(mappedBy="order",cascade=CascadeType.ALL,orphanRemoval=true) @OrderBy("id ASC") public List<OrderStatusHistory> history=new ArrayList<>();
 protected CustomerOrder(){}
 public CustomerOrder(String number,long customer,long cart,long cartVersion,BigDecimal amount,String currency,DeliveryAddress address,Instant now){
  orderNumber=number;customerId=customer;sourceCartId=cart;sourceCartVersion=cartVersion;subtotal=amount;totalAmount=amount;this.currency=currency;shippingAddress=address;
  status=OrderStatus.CREATED;paymentStatus=PaymentStatus.NOT_STARTED;createdAt=now;updatedAt=now;nextAttemptAt=now;workAction=WorkAction.RESERVE;
  history.add(new OrderStatusHistory(this,null,status,"CHECKOUT_ACCEPTED",ActorType.CUSTOMER,customer,now));
 }
 public void touch(Instant now){updatedAt=now.isAfter(updatedAt)?now:updatedAt.plusNanos(1000);}
}
