package com.lg.ecommerce.inventory.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Check;
import com.lg.ecommerce.inventory.enums.ReservationStatus;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name="stock_reservations",uniqueConstraints={
 @UniqueConstraint(name="uk_reservation_uuid",columnNames="reservation_id"),
 @UniqueConstraint(name="uk_reservation_business",columnNames={"inventory_id","requester_id","reference_id"})},
 indexes=@Index(name="idx_reservation_expiry",columnList="status,expires_at"))
@Check(constraints="quantity > 0 and requester_id > 0")
public class StockReservation {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="reservation_id",nullable=false,updatable=false) private UUID reservationId;
    @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="inventory_id",nullable=false,updatable=false) private Inventory inventory;
    @Column(name="reference_id",nullable=false,updatable=false,length=100) private String referenceId;
    @Column(name="requester_id",nullable=false,updatable=false) private long requesterId;
    @Column(nullable=false,updatable=false,length=80) private String trustedCaller;
    @Column(nullable=false,updatable=false) private int quantity;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=16) private ReservationStatus status;
    @Column(name="expires_at",nullable=false,updatable=false) private LocalDateTime expiresAt;
    private LocalDateTime confirmedAt;
    private LocalDateTime releasedAt;
    @Column(nullable=false,updatable=false) private LocalDateTime createdAt;
    @Column(nullable=false) private LocalDateTime updatedAt;
    @Version @Column(nullable=false) private Long version;
    protected StockReservation() {}
    public StockReservation(Inventory inventory,String reference,long requester,String caller,int quantity,LocalDateTime now,LocalDateTime expires) {
        if(quantity<=0 || requester<=0 || !expires.isAfter(now)) throw new IllegalArgumentException("Invalid reservation");
        this.inventory=inventory; this.referenceId=reference; this.requesterId=requester; this.trustedCaller=caller; this.quantity=quantity;
        reservationId=UUID.randomUUID(); status=ReservationStatus.RESERVED; createdAt=now; updatedAt=now; expiresAt=expires;
    }
    public void transition(ReservationStatus next,LocalDateTime now){
        if(status!=ReservationStatus.RESERVED || next==ReservationStatus.RESERVED) throw new IllegalStateException("Illegal transition");
        status=next; updatedAt=now;
        if(next==ReservationStatus.CONFIRMED) confirmedAt=now;
        else releasedAt=now;
    }
    public Long getId(){return id;}
    public UUID getReservationId(){return reservationId;}
    public Inventory getInventory(){return inventory;}
    public String getReferenceId(){return referenceId;}
    public long getRequesterId(){return requesterId;}
    public String getTrustedCaller(){return trustedCaller;}
    public int getQuantity(){return quantity;}
    public ReservationStatus getStatus(){return status;}
    public LocalDateTime getExpiresAt(){return expiresAt;}
    public LocalDateTime getConfirmedAt(){return confirmedAt;}
    public LocalDateTime getReleasedAt(){return releasedAt;}
    public LocalDateTime getCreatedAt(){return createdAt;}
    public LocalDateTime getUpdatedAt(){return updatedAt;}
}
