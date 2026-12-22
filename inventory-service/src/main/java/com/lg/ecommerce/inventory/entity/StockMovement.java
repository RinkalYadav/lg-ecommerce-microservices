package com.lg.ecommerce.inventory.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.Check;
import com.lg.ecommerce.inventory.enums.StockMovementType;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity @Immutable
@Table(name="stock_movements",uniqueConstraints=@UniqueConstraint(name="uk_movement_uuid",columnNames="movement_id"),indexes=@Index(name="idx_movement_history",columnList="inventory_id,created_at"))
@Check(constraints="quantity >= 0 and previous_total_quantity >= 0 and new_total_quantity >= 0 and previous_reserved_quantity >= 0 and new_reserved_quantity >= 0 and previous_reserved_quantity <= previous_total_quantity and new_reserved_quantity <= new_total_quantity")
public class StockMovement {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="movement_id",nullable=false,updatable=false) private UUID movementId;
    @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="inventory_id",nullable=false,updatable=false) private Inventory inventory;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=30) private StockMovementType movementType;
    @Column(nullable=false) private int quantity;
    @Column(name="previous_total_quantity",nullable=false) private int previousTotalQuantity;
    @Column(name="new_total_quantity",nullable=false) private int newTotalQuantity;
    @Column(name="previous_reserved_quantity",nullable=false) private int previousReservedQuantity;
    @Column(name="new_reserved_quantity",nullable=false) private int newReservedQuantity;
    @Column(length=100) private String referenceId;
    private UUID reservationId;
    @Column(nullable=false,length=100) private String performedBy;
    @Column(nullable=false,length=500) private String reason;
    @Column(name="created_at",nullable=false,updatable=false) private LocalDateTime createdAt;
    protected StockMovement(){}
    public StockMovement(Inventory inventory,StockMovementType type,int quantity,int previousTotal,int previousReserved,String reference,UUID reservation,String actor,String reason,LocalDateTime now){
        this.inventory=inventory; movementId=UUID.randomUUID(); movementType=type; this.quantity=quantity;
        previousTotalQuantity=previousTotal; newTotalQuantity=inventory.getTotalQuantity();
        previousReservedQuantity=previousReserved; newReservedQuantity=inventory.getReservedQuantity();
        referenceId=reference; reservationId=reservation; performedBy=actor; this.reason=reason; createdAt=now;
    }
    public Long getId(){return id;}
    public UUID getMovementId(){return movementId;}
    public StockMovementType getMovementType(){return movementType;}
    public int getQuantity(){return quantity;}
    public int getPreviousTotalQuantity(){return previousTotalQuantity;}
    public int getNewTotalQuantity(){return newTotalQuantity;}
    public int getPreviousReservedQuantity(){return previousReservedQuantity;}
    public int getNewReservedQuantity(){return newReservedQuantity;}
    public String getReferenceId(){return referenceId;}
    public UUID getReservationId(){return reservationId;}
    public String getPerformedBy(){return performedBy;}
    public String getReason(){return reason;}
    public LocalDateTime getCreatedAt(){return createdAt;}
}
