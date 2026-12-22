package com.lg.ecommerce.cart.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Check;
import java.time.LocalDateTime;
import java.math.BigDecimal;
@Entity
@Table(name="cart_items",uniqueConstraints=@UniqueConstraint(name="uk_cart_item_product",columnNames={"cart_id","product_id"}),
 indexes={@Index(name="idx_cart_item_cart",columnList="cart_id"),@Index(name="idx_cart_item_product",columnList="product_id")})
@Check(constraints="product_id > 0 and seller_id > 0 and quantity > 0 and unit_price_snapshot >= 0 and currency = 'INR'")
public class CartItem {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="cart_id",nullable=false,updatable=false) private Cart cart;
    @Column(name="product_id",nullable=false,updatable=false) private Long productId;
    @Column(name="seller_id",nullable=false) private Long sellerId;
    @Column(nullable=false,length=200) private String productName;
    @Column(nullable=false,length=50) private String sku;
    @Column(nullable=false) private int quantity;
    @Column(name="unit_price_snapshot",nullable=false,precision=12,scale=2) private BigDecimal unitPriceSnapshot;
    @Column(nullable=false,length=3) private String currency;
    @Version @Column(nullable=false) private Long version;
    @Column(nullable=false,updatable=false) private LocalDateTime createdAt;
    @Column(nullable=false) private LocalDateTime updatedAt;
    protected CartItem(){}
    public CartItem(Cart cart,long productId,long sellerId,String name,String sku,int quantity,BigDecimal price,String currency,LocalDateTime now){
        if(productId<=0)throw new IllegalArgumentException("Invalid product");
        this.cart=cart;this.productId=productId;createdAt=now;update(sellerId,name,sku,quantity,price,currency,now);
    }
    public void update(long sellerId,String name,String sku,int qty,BigDecimal price,String currency,LocalDateTime now){
        if(sellerId<=0||qty<=0||price.signum()<0||!"INR".equals(currency))throw new IllegalArgumentException("Invalid cart item");
        this.sellerId=sellerId;this.productName=name;this.sku=sku;this.quantity=qty;this.unitPriceSnapshot=price;this.currency=currency;
        updatedAt=updatedAt!=null&&!now.isAfter(updatedAt)?updatedAt.plusNanos(1000):now;
    }
    public Long getId(){return id;}
    public Long getProductId(){return productId;}
    public Long getSellerId(){return sellerId;}
    public String getProductName(){return productName;}
    public String getSku(){return sku;}
    public int getQuantity(){return quantity;}
    public BigDecimal getUnitPriceSnapshot(){return unitPriceSnapshot;}
    public String getCurrency(){return currency;}
    public Long getVersion(){return version;}
}
