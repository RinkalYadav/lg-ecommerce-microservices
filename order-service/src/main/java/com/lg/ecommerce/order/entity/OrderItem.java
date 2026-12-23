package com.lg.ecommerce.order.entity;
import jakarta.persistence.*;
import org.hibernate.annotations.Check;
import java.math.BigDecimal;
@Entity @Table(name="order_items",uniqueConstraints=@UniqueConstraint(name="uk_order_item_product",columnNames={"order_id","product_id"}))
@Check(constraints="product_id > 0 and seller_id > 0 and quantity > 0 and unit_price >= 0 and line_total >= 0")
public class OrderItem {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="order_id",nullable=false,updatable=false) public CustomerOrder order;
 @Column(name="product_id",nullable=false,updatable=false) public Long productId;
 @Column(name="seller_id",nullable=false,updatable=false) public Long sellerId;
 @Column(nullable=false,updatable=false,length=200) public String productName;
 @Column(nullable=false,updatable=false,length=50) public String sku;
 @Column(nullable=false,updatable=false) public int quantity;
 @Column(name="unit_price",nullable=false,precision=12,scale=2,updatable=false) public BigDecimal unitPrice;
 @Column(name="line_total",nullable=false,precision=18,scale=2,updatable=false) public BigDecimal lineTotal;
 @Column(nullable=false,length=3,updatable=false) public String currency;
 protected OrderItem(){}
 public OrderItem(CustomerOrder order,Long productId,Long sellerId,String name,String sku,int quantity,BigDecimal unitPrice,String currency){
  this.order=order;this.productId=productId;this.sellerId=sellerId;productName=name;this.sku=sku;this.quantity=quantity;this.unitPrice=unitPrice;lineTotal=unitPrice.multiply(BigDecimal.valueOf(quantity));this.currency=currency;
 }
}
