package com.lg.ecommerce.product.entity;

import com.lg.ecommerce.product.enums.ProductStatus;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Locale;

@Entity
@org.hibernate.annotations.Check(constraints = "price > 0 and seller_id > 0 and currency = 'INR' and status in ('ACTIVE', 'INACTIVE', 'DELETED')")
@Table(name = "products",
        uniqueConstraints = @UniqueConstraint(name = "uk_product_seller_sku", columnNames = {"seller_id", "sku"}),
        indexes = {
            @Index(name = "idx_product_category", columnList = "category_id"),
            @Index(name = "idx_product_seller", columnList = "seller_id"),
            @Index(name = "idx_product_status", columnList = "status"),
            @Index(name = "idx_product_brand", columnList = "brand"),
            @Index(name = "idx_product_price", columnList = "price")
        })
public class Product {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 200)
    private String name;
    @Column(nullable = false, length = 5000)
    private String description;
    @Column(nullable = false, length = 50)
    private String sku;
    @Column(nullable = false, length = 100)
    private String brand;
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;
    @Column(nullable = false, length = 3, updatable = false)
    private String currency = "INR";
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;
    @Column(name = "seller_id", nullable = false, updatable = false)
    private Long sellerId;
    @Column(name = "image_url", length = 2048)
    private String imageUrl;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProductStatus status = ProductStatus.ACTIVE;
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
    @Version
    @Column(nullable = false)
    private Long version;

    protected Product() {}

    public Product(Long sellerId, String name, String description, String sku,
                   String brand, BigDecimal price, Category category, String imageUrl) {
        this.sellerId = sellerId;
        update(name, description, sku, brand, price, category, imageUrl);
    }

    public static String normalizeSku(String sku) {
        return sku.strip().toUpperCase(Locale.ROOT);
    }

    public void update(String name, String description, String sku, String brand,
                       BigDecimal price, Category category, String imageUrl) {
        this.name = name;
        this.description = description;
        this.sku = normalizeSku(sku);
        this.brand = brand;
        this.price = price;
        this.category = category;
        this.imageUrl = imageUrl;
    }

    public void changeStatus(ProductStatus status) { this.status = status; }

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() { updatedAt = LocalDateTime.now(); }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getSku() { return sku; }
    public String getBrand() { return brand; }
    public BigDecimal getPrice() { return price; }
    public String getCurrency() { return currency; }
    public Category getCategory() { return category; }
    public Long getSellerId() { return sellerId; }
    public String getImageUrl() { return imageUrl; }
    public ProductStatus getStatus() { return status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
}
