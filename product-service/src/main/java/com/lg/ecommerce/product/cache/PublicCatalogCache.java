package com.lg.ecommerce.product.cache;

import com.lg.ecommerce.product.dto.request.ProductQuery;
import com.lg.ecommerce.product.dto.response.*;
import com.lg.ecommerce.product.service.CategoryService;
import com.lg.ecommerce.product.service.ProductService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import java.util.function.Supplier;

@Service
public class PublicCatalogCache {
    private static final Logger log = LoggerFactory.getLogger(PublicCatalogCache.class);
    private final ProductService products;
    private final CategoryService categories;
    private final CatalogRevision revision;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final ProductCacheProperties settings;
    private final MeterRegistry meters;
    private final AtomicLong retryAt = new AtomicLong();
    private final Object[] stripes = new Object[64];

    public PublicCatalogCache(ProductService products, CategoryService categories, CatalogRevision revision,
                              StringRedisTemplate redis, ObjectMapper json, ProductCacheProperties settings,
                              MeterRegistry meters) {
        this.products = products;
        this.categories = categories;
        this.revision = revision;
        this.redis = redis;
        this.json = json;
        this.settings = settings;
        this.meters = meters;
        for (int i = 0; i < stripes.length; i++) stripes[i] = new Object();
    }

    public ProductResponse product(Long id, boolean authoritative) {
        return cached("details", String.valueOf(id), settings.getProductTtl(), !authoritative && id != null && id > 0,
                new TypeReference<ProductResponse>() {}, () -> products.get(id), value -> true);
    }
    public CategoryResponse category(Long id) {
        return cached("category", String.valueOf(id), settings.getCategoryTtl(), id != null && id > 0,
                new TypeReference<CategoryResponse>() {}, () -> categories.get(id), value -> true);
    }
    public List<CategoryResponse> categories() {
        return cached("categories", "active", settings.getCategoryTtl(), true,
                new TypeReference<List<CategoryResponse>>() {}, categories::list, value -> true);
    }
    public PageResponse<ProductResponse> catalog(ProductQuery query) {
        boolean eligible = ProductCacheKeyGenerator.eligible(query);
        return cached("catalog", eligible ? ProductCacheKeyGenerator.catalog(query) : "",
                settings.getCatalogTtl(), eligible, new TypeReference<PageResponse<ProductResponse>>() {},
                () -> products.list(query), value -> !value.content().isEmpty());
    }

    private <T> T cached(String name, String identity, Duration ttl, boolean eligible, TypeReference<T> type,
                         Supplier<T> loader, Predicate<T> admission) {
        if (!settings.isEnabled() || !eligible || TransactionSynchronizationManager.isActualTransactionActive()) {
            request(name, "bypass");
            return load(name, loader);
        }
        if (coolingDown()) return fallback(name, loader);

        // Read the committed generation BEFORE reading Redis or loading the DB DTO.
        // A reader that races a writer can only populate its older, now unreachable generation.
        String key = settings.getPrefix() + ":" + name + "::" + revision.current() + ":" + identity;
        try {
            T hit = read(name, key, type);
            if (hit != null) {
                request(name, "hit");
                return hit;
            }
        } catch (RuntimeException e) {
            failed(name, "read", e);
            return fallback(name, loader);
        }

        // Single JVM, bounded stripe count. Recheck after waiting; not a distributed lock.
        synchronized (stripes[Math.floorMod(key.hashCode(), stripes.length)]) {
            if (coolingDown()) return fallback(name, loader);
            try {
                T hit = read(name, key, type);
                if (hit != null) {
                    request(name, "hit");
                    return hit;
                }
            } catch (RuntimeException e) {
                failed(name, "read", e);
                return fallback(name, loader);
            }
            request(name, "miss");
            T value = load(name, loader); // Business exceptions propagate; never cached.
            if (value == null || !admission.test(value)) return value;
            try {
                String encoded = json.writeValueAsString(value);
                if (bytes(encoded) <= settings.getMaxValueBytes()) {
                    Timer.Sample timer = Timer.start(meters);
                    try {
                        // Subtract up to 10% to spread expirations without exceeding freshness bounds.
                        long millis = ttl.toMillis();
                        long jitter = ThreadLocalRandom.current().nextLong(Math.max(1, millis / 10));
                        redis.opsForValue().set(key, encoded, Duration.ofMillis(millis - jitter));
                        meters.counter("product.cache.puts", "cache", name).increment();
                    } finally {
                        timer.stop(meters.timer("product.cache.redis.latency", "operation", "write"));
                    }
                }
            } catch (RuntimeException e) {
                failed(name, "write", e);
            }
            return value;
        }
    }
    private <T> T read(String name, String key, TypeReference<T> type) {
        Timer.Sample timer = Timer.start(meters);
        try {
            String value = redis.opsForValue().get(key);
            if (value == null) return null;
            if (bytes(value) > settings.getMaxValueBytes()) throw new IllegalArgumentException("Oversized cache entry");
            return json.readValue(value, type);
        } finally {
            timer.stop(meters.timer("product.cache.redis.latency", "operation", "read"));
        }
    }
    private static int bytes(String value) { return value.getBytes(StandardCharsets.UTF_8).length; }
    private boolean coolingDown() { return System.currentTimeMillis() < retryAt.get(); }
    private void failed(String name, String operation, RuntimeException error) {
        long now = System.currentTimeMillis();
        long previous = retryAt.getAndAccumulate(now + settings.getRetryDelay().toMillis(), Math::max);
        meters.counter("product.cache.errors", "cache", name, "operation", operation).increment();
        if (previous <= now) log.warn("Optional catalog cache {} failed ({}); using database", operation, error.getClass().getSimpleName());
    }
    private void request(String name, String result) {
        meters.counter("product.cache.requests", "cache", name, "result", result).increment();
    }
    private <T> T load(String name, Supplier<T> loader) {
        meters.counter("product.cache.db.loads", "cache", name).increment();
        return loader.get();
    }
    private <T> T fallback(String name, Supplier<T> loader) {
        request(name, "fallback");
        return load(name, loader);
    }
}
