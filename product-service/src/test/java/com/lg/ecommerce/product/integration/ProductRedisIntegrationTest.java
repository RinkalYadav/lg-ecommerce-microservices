package com.lg.ecommerce.product.integration;

import com.lg.ecommerce.product.cache.*;
import com.lg.ecommerce.product.dto.request.*;
import com.lg.ecommerce.product.dto.response.*;
import com.lg.ecommerce.product.enums.ProductStatus;
import com.lg.ecommerce.product.exception.ProductNotFoundException;
import com.lg.ecommerce.product.security.CurrentAccount;
import com.lg.ecommerce.product.service.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.hibernate.SessionFactory;
import jakarta.persistence.EntityManagerFactory;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:s10redis;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "product.cache.enabled=true", "product.cache.product-ttl=4s",
        "product.cache.category-ttl=4s", "product.cache.catalog-ttl=4s",
        "spring.jpa.properties.hibernate.generate_statistics=true"
})
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named="PRODUCT_REDIS_TEST", matches="true")
class ProductRedisIntegrationTest {
    private static final String PREFIX = "lg:s10test:" + UUID.randomUUID();
    @DynamicPropertySource static void settings(DynamicPropertyRegistry r) {
        r.add("product.cache.prefix", () -> PREFIX);
        r.add("spring.data.redis.host", () -> System.getenv().getOrDefault("PRODUCT_REDIS_TEST_HOST", "127.0.0.1"));
        r.add("spring.data.redis.port", () -> System.getenv().getOrDefault("PRODUCT_REDIS_TEST_PORT", "6380"));
        r.add("spring.data.redis.password", () -> System.getenv().getOrDefault("PRODUCT_REDIS_TEST_PASSWORD", ""));
    }

    @Autowired PublicCatalogCache cache;
    @Autowired CatalogRevision revision;
    @Autowired ProductService products;
    @Autowired CategoryService categories;
    @Autowired StringRedisTemplate redis;
    @Autowired MeterRegistry meters;
    @Autowired TransactionTemplate tx;
    @Autowired EntityManagerFactory emf;
    @Autowired ObjectMapper json;

    private Long categoryId, productId;
    private String sku;

    @BeforeEach void fixture() {
        assertEquals("PONG", redis.execute((org.springframework.data.redis.core.RedisCallback<String>) connection -> connection.ping()));
        login("ADMIN");
        categoryId = categories.create(new CategoryRequest("Category " + UUID.randomUUID(), "test")).id();
        login("SELLER");
        sku = "S10-" + UUID.randomUUID();
        productId = products.create(request("100.00")).id();
    }
    @AfterEach void clearContext() { SecurityContextHolder.clearContext(); }

    private void login(String role) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new CurrentAccount(5L, "s10@example.test", role, true), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }
    private ProductRequest request(String price) {
        return new ProductRequest("Test TV", "Test", sku, "LG", new BigDecimal(price), categoryId, null);
    }
    private String detailKey(String generation) { return PREFIX + ":details::" + generation + ":" + productId; }
    private double loads() {
        var counter = meters.find("product.cache.db.loads").tag("cache","details").counter();
        return counter == null ? 0 : counter.count();
    }

    @Test void realRedisHitPriceCategoryStatusAndOldGeneration() {
        var stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        double before = loads();
        String generation = revision.current();
        var initial = cache.product(productId,false);
        long cold = stats.getPrepareStatementCount();
        assertTrue(cold > 0);
        assertEquals(initial, cache.product(productId,false));
        assertEquals(before + 1, loads());
        // JDBC generation read is NOT in Hibernate's SQL statistic.
        assertEquals(cold, stats.getPrepareStatementCount());
        String oldKey = detailKey(generation);
        assertTrue(Boolean.TRUE.equals(redis.hasKey(oldKey)));
        assertTrue(redis.getExpire(oldKey) >= 0);
        products.update(productId, request("120.00"));
        assertNotEquals(generation, revision.current());
        // Simulate old reader writing its stale result after commit.
        redis.opsForValue().set(oldKey, json.writeValueAsString(initial), Duration.ofSeconds(4));
        assertEquals(0, new BigDecimal("120.00").compareTo(cache.product(productId,false).price()));
        assertTrue(loads() > before + 1);
        var categoryOld = cache.category(categoryId);
        cache.categories();
        var query = ProductQuery.parse(new LinkedMultiValueMap<>());
        assertFalse(cache.catalog(query).content().isEmpty());
        login("ADMIN");
        categories.update(categoryId, new CategoryRequest("Renamed " + UUID.randomUUID(), "changed"));
        assertNotEquals(categoryOld.name(), cache.category(categoryId).name());
        assertEquals(cache.category(categoryId).name(), cache.product(productId,false).category().name());
        assertTrue(cache.categories().stream().anyMatch(c -> c.id().equals(categoryId) && c.name().equals(cache.category(categoryId).name())));
        login("SELLER");
        products.changeStatus(productId, ProductStatus.INACTIVE);
        assertThrows(ProductNotFoundException.class, () -> cache.product(productId,false));
        products.changeStatus(productId, ProductStatus.ACTIVE);
        assertNotNull(cache.product(productId,false));
        products.delete(productId);
        assertThrows(ProductNotFoundException.class, () -> cache.product(productId,false));
    }

    @Test void rolledBackWriteDoesNotChangeGenerationOrCache() {
        var old = cache.product(productId,false);
        String generation = revision.current();
        tx.executeWithoutResult(status -> {
            products.update(productId, request("999.00"));
            // Cache bypasses any call within a transaction.
            assertEquals(0, new BigDecimal("999.00").compareTo(cache.product(productId,false).price()));
            status.setRollbackOnly();
        });
        assertEquals(generation, revision.current());
        assertEquals(old, cache.product(productId,false));
        assertEquals(old.price(), products.get(productId).price());
    }

    @Test void expiryReloadsAndConcurrentMissesShareOneLoad() throws Exception {
        double before = loads();
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            var tasks = java.util.stream.IntStream.range(0, 6)
                    .mapToObj(i -> (Callable<ProductResponse>) () -> cache.product(productId,false)).toList();
            for (var future : pool.invokeAll(tasks, 10, TimeUnit.SECONDS)) assertEquals(productId, future.get().id());
        } finally { pool.shutdownNow(); }
        assertEquals(before + 1, loads());
        String key = detailKey(revision.current());
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (Boolean.TRUE.equals(redis.hasKey(key)) && System.nanoTime() < deadline) Thread.sleep(100);
        assertFalse(Boolean.TRUE.equals(redis.hasKey(key)));
        assertEquals(productId, cache.product(productId,false).id());
        assertEquals(before + 2, loads());
        assertTrue(Boolean.TRUE.equals(redis.hasKey(key)));
    }
}
