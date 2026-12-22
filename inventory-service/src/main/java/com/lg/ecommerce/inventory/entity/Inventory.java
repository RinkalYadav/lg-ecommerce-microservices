package com.lg.ecommerce.inventory.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Check;
import java.time.LocalDateTime;

@Entity
@Table(name="inventory",uniqueConstraints=@UniqueConstraint(name="uk_inventory_product",columnNames="product_id"),indexes=@Index(name="idx_inventory_seller",columnList="seller_id"))
@Check(constraints="product_id > 0 and seller_id > 0 and total_quantity >= 0 and reserved_quantity >= 0 and reserved_quantity <= total_quantity")
public class Inventory {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="product_id",nullable=false,updatable=false) private Long productId;
    @Column(name="seller_id",nullable=false,updatable=false) private Long sellerId;
    @Column(name="total_quantity",nullable=false) private int totalQuantity;
    @Column(name="reserved_quantity",nullable=false) private int reservedQuantity;
    @Version @Column(nullable=false) private Long version;
    @Column(nullable=false,updatable=false) private LocalDateTime createdAt;
    @Column(nullable=false) private LocalDateTime updatedAt;
    protected Inventory() {}
    public Inventory(long productId,long sellerId,int total,LocalDateTime now) {
        if(productId<=0 || sellerId<=0 || total<0) throw new IllegalArgumentException("Invalid inventory");
        this.productId=productId; this.sellerId=sellerId; this.totalQuantity=total; this.createdAt=now; this.updatedAt=now;
    }
    public void change(int total,int reserved,LocalDateTime now) {
        if(total<0 || reserved<0 || reserved>total) throw new IllegalArgumentException("Invalid stock invariant");
        totalQuantity=total; reservedQuantity=reserved; updatedAt=now;
    }
    public Long getId(){return id;}
    public Long getProductId(){return productId;}
    public Long getSellerId(){return sellerId;}
    public int getTotalQuantity(){return totalQuantity;}
    public int getReservedQuantity(){return reservedQuantity;}
    public int getAvailableQuantity(){return totalQuantity-reservedQuantity;}
    public Long getVersion(){return version;}
    public LocalDateTime getCreatedAt(){return createdAt;}
    public LocalDateTime getUpdatedAt(){return updatedAt;}
}
