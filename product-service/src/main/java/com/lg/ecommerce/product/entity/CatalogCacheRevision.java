package com.lg.ecommerce.product.entity;

import jakarta.persistence.*;

/** A single shared durable revision, not cached in Redis. */
@Entity
@Table(name = "catalog_cache_revision")
public class CatalogCacheRevision {
    @Id
    private Integer id;
    @Column(nullable = false, length = 36)
    private String revision;

    protected CatalogCacheRevision() {}
}
