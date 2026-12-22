package com.lg.ecommerce.cart.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Check;
import java.time.LocalDateTime;
import java.util.*;
@Entity
@Table(name="carts",uniqueConstraints=@UniqueConstraint(name="uk_cart_customer",columnNames="customer_id"))
@Check(constraints="customer_id > 0")
public class Cart {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="customer_id",nullable=false,updatable=false) private Long customerId;
    @Version @Column(nullable=false) private Long version;
    @Column(nullable=false,updatable=false) private LocalDateTime createdAt;
    @Column(nullable=false) private LocalDateTime updatedAt;
    @OneToMany(mappedBy="cart",cascade=CascadeType.ALL,orphanRemoval=true,fetch=FetchType.LAZY)
    @OrderBy("id ASC") private List<CartItem> items=new ArrayList<>();
    protected Cart(){}
    public Cart(long customerId,LocalDateTime now){if(customerId<=0)throw new IllegalArgumentException("Invalid customer");this.customerId=customerId;createdAt=now;updatedAt=now;}
    public void add(CartItem item){items.add(item);}
    public void remove(CartItem item){items.remove(item);}
    public void clear(){items.clear();}
    // Make the parent dirty on EVERY actual child mutation, including two changes in one clock tick.
    public void touch(LocalDateTime now){updatedAt=now.isAfter(updatedAt)?now:updatedAt.plusNanos(1000);}
    public Long getId(){return id;}
    public Long getCustomerId(){return customerId;}
    public Long getVersion(){return version;}
    public LocalDateTime getCreatedAt(){return createdAt;}
    public LocalDateTime getUpdatedAt(){return updatedAt;}
    public List<CartItem> getItems(){return Collections.unmodifiableList(items);}
}
