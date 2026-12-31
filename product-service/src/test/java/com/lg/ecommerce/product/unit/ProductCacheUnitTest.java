package com.lg.ecommerce.product.unit;

import com.lg.ecommerce.product.cache.*;
import com.lg.ecommerce.product.dto.request.ProductQuery;
import com.lg.ecommerce.product.dto.response.ProductResponse;
import com.lg.ecommerce.product.exception.ProductNotFoundException;
import com.lg.ecommerce.product.service.CategoryService;
import com.lg.ecommerce.product.service.ProductService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.util.LinkedMultiValueMap;
import tools.jackson.databind.ObjectMapper;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductCacheUnitTest {
    private static ProductQuery query(String... pairs) {
        var map = new LinkedMultiValueMap<String,String>();
        for (int i = 0; i < pairs.length; i += 2) map.add(pairs[i], pairs[i+1]);
        return ProductQuery.parse(map);
    }

    @Test void canonicalKeysAndBoundedEligibility() {
        assertEquals(ProductCacheKeyGenerator.catalog(query()), ProductCacheKeyGenerator.catalog(query("page","0","size","10","sortBy","createdAt","sortDir","desc")));
        assertNotEquals(ProductCacheKeyGenerator.catalog(query()), ProductCacheKeyGenerator.catalog(query("categoryId","1")));
        assertNotEquals(ProductCacheKeyGenerator.catalog(query()), ProductCacheKeyGenerator.catalog(query("sortDir","asc")));
        assertNotEquals(ProductCacheKeyGenerator.catalog(query()), ProductCacheKeyGenerator.catalog(query("page","1")));
        assertEquals(ProductCacheKeyGenerator.catalog(query("minPrice","12.00")), ProductCacheKeyGenerator.catalog(query("minPrice","12")));
        assertTrue(ProductCacheKeyGenerator.eligible(query("categoryId","1","size","20")));
        assertFalse(ProductCacheKeyGenerator.eligible(query("keyword","custom search")));
        assertFalse(ProductCacheKeyGenerator.eligible(query("brand","LG")));
        assertFalse(ProductCacheKeyGenerator.eligible(query("sellerId","4")));
        assertFalse(ProductCacheKeyGenerator.eligible(query("minPrice","12")));
        assertFalse(ProductCacheKeyGenerator.eligible(query("page","3")));
        assertFalse(ProductCacheKeyGenerator.eligible(query("size","100")));
    }

    @Test void ttlAndPrefixBounds() {
        var settings = new ProductCacheProperties();
        assertEquals(Duration.ofMinutes(10), settings.getProductTtl());
        assertEquals(Duration.ofMinutes(30), settings.getCategoryTtl());
        assertEquals(Duration.ofMinutes(2), settings.getCatalogTtl());
        assertThrows(IllegalArgumentException.class, () -> settings.setProductTtl(Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> settings.setPrefix("invalid*"));
    }

    @Test void disabledAndAuthoritativeNeverTouchRedis() {
        var products = mock(ProductService.class);
        var revision = mock(CatalogRevision.class);
        var redis = mock(StringRedisTemplate.class);
        var settings = new ProductCacheProperties();
        var response = mock(ProductResponse.class);
        when(products.get(1L)).thenReturn(response);
        var cache = new PublicCatalogCache(products, mock(CategoryService.class), revision, redis,
                mock(ObjectMapper.class), settings, new SimpleMeterRegistry());
        assertSame(response, cache.product(1L, false));
        settings.setEnabled(true);
        assertSame(response, cache.product(1L, true));
        verify(products, times(2)).get(1L);
        verifyNoInteractions(redis, revision);
    }

    @Test void outageFallsBackAndDoesNotSwallowBusinessException() {
        var products = mock(ProductService.class);
        var revision = mock(CatalogRevision.class);
        when(revision.current()).thenReturn("test-revision");
        var redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked") ValueOperations<String,String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenThrow(new org.springframework.data.redis.RedisConnectionFailureException("offline"));
        var settings = new ProductCacheProperties(); settings.setEnabled(true);
        var response = mock(ProductResponse.class);
        when(products.get(1L)).thenReturn(response);
        when(products.get(2L)).thenThrow(new ProductNotFoundException());
        var meters = new SimpleMeterRegistry();
        var cache = new PublicCatalogCache(products, mock(CategoryService.class), revision, redis, mock(ObjectMapper.class), settings, meters);
        assertSame(response, cache.product(1L, false));
        assertThrows(ProductNotFoundException.class, () -> cache.product(2L, false));
        verify(values, times(1)).get(anyString());
        assertEquals(1.0, meters.get("product.cache.errors").counter().count());
        assertEquals(2.0, meters.get("product.cache.requests").tag("result","fallback").counter().count());
    }
}
