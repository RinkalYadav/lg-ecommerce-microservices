package com.lg.ecommerce.product.cache;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import java.time.Duration;

@Component
@ConfigurationProperties(prefix = "product.cache")
public class ProductCacheProperties {
    private boolean enabled = false;
    private String prefix = "lg:dev:product:v1";
    private Duration productTtl = Duration.ofMinutes(10);
    private Duration categoryTtl = Duration.ofMinutes(30);
    private Duration catalogTtl = Duration.ofMinutes(2);
    private Duration retryDelay = Duration.ofSeconds(5);
    private int maxValueBytes = 131072;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getPrefix() { return prefix; }
    public void setPrefix(String prefix) {
        if (prefix == null || !prefix.matches("[a-zA-Z0-9:_-]{1,80}")) throw new IllegalArgumentException("Invalid cache prefix");
        this.prefix = prefix;
    }
    public Duration getProductTtl() { return productTtl; }
    public void setProductTtl(Duration value) { productTtl = ttl(value); }
    public Duration getCategoryTtl() { return categoryTtl; }
    public void setCategoryTtl(Duration value) { categoryTtl = ttl(value); }
    public Duration getCatalogTtl() { return catalogTtl; }
    public void setCatalogTtl(Duration value) { catalogTtl = ttl(value); }
    public Duration getRetryDelay() { return retryDelay; }
    public void setRetryDelay(Duration value) { retryDelay = ttl(value); }
    public int getMaxValueBytes() { return maxValueBytes; }
    public void setMaxValueBytes(int value) {
        if (value < 1024 || value > 1048576) throw new IllegalArgumentException("Invalid cache payload limit");
        maxValueBytes = value;
    }
    private static Duration ttl(Duration value) {
        if (value == null || value.compareTo(Duration.ofSeconds(1)) < 0 || value.compareTo(Duration.ofHours(1)) > 0)
            throw new IllegalArgumentException("Cache duration must be between 1 second and 1 hour");
        return value;
    }
}
