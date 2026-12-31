package com.lg.ecommerce.product.unit;

import com.lg.ecommerce.product.dto.request.*;
import com.lg.ecommerce.product.entity.*;
import com.lg.ecommerce.product.enums.ProductStatus;
import com.lg.ecommerce.product.exception.*;
import com.lg.ecommerce.product.mapper.CatalogMapper;
import com.lg.ecommerce.product.repository.*;
import com.lg.ecommerce.product.security.CurrentAccount;
import com.lg.ecommerce.product.service.impl.*;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.LinkedMultiValueMap;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class CatalogUnitTest {
    ProductRepository products;
    CategoryRepository categories;
    ProductServiceImpl service;
    CategoryServiceImpl categoryService;
    Category category;

    @BeforeEach void setup() {
        products=mock(ProductRepository.class);
        categories=mock(CategoryRepository.class);
        service=new ProductServiceImpl(products,categories,mock(com.lg.ecommerce.product.cache.CatalogRevision.class));
        categoryService=new CategoryServiceImpl(categories,products,mock(com.lg.ecommerce.product.cache.CatalogRevision.class));
        category=new Category(" Electronics ", "description");
        login(2L,"SELLER");
    }

    void login(long id,String role) {
        var context=SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new CurrentAccount(id,"seller@example.test",role,true),null,List.of()));
        SecurityContextHolder.setContext(context);
    }

    @AfterEach void cleanup() { SecurityContextHolder.clearContext(); }

    @Test void createUsesAuthenticatedIdAndNormalizesSku() {
        when(categories.findLockedById(1L)).thenReturn(Optional.of(category));
        when(products.saveAndFlush(any(Product.class))).thenAnswer(i->i.getArgument(0));
        var result=service.create(request(" sku-aa "));
        assertEquals(2L,result.sellerId());
        assertEquals("SKU-AA",result.sku());
        assertEquals("INR",result.currency());
        assertEquals(ProductStatus.ACTIVE,result.status());
        assertEquals("Electronics",result.category().name());
    }

    @Test void duplicateSkuAndInactiveCategory() {
        when(categories.findLockedById(1L)).thenReturn(Optional.of(category));
        when(products.existsBySellerIdAndSku(2L,"SKU-AA")).thenReturn(true);
        assertThrows(DuplicateSkuException.class,()->service.create(request("sku-aa")));
        category.deactivate();
        assertThrows(InactiveCategoryException.class,()->service.create(request("sku-ab")));
        verify(products,never()).saveAndFlush(any());
    }

    @Test void ownershipAndStatus() {
        Product other=new Product(3L,"TV","desc","SKU-AA","LG",BigDecimal.TEN,category,null);
        when(products.findById(9L)).thenReturn(Optional.of(other));
        assertThrows(ProductOwnershipException.class,()->service.update(9L,request("SKU-BB")));
        assertThrows(ProductOwnershipException.class,()->service.delete(9L));
        login(3L,"SELLER");
        when(products.saveAndFlush(any(Product.class))).thenAnswer(i->i.getArgument(0));
        assertThrows(InvalidProductStatusException.class,()->service.changeStatus(9L,ProductStatus.DELETED));
        service.changeStatus(9L,ProductStatus.INACTIVE);
        assertThrows(ProductNotFoundException.class,()->service.get(9L));
        service.delete(9L);
        assertEquals(ProductStatus.DELETED,other.getStatus());
        assertThrows(ProductNotFoundException.class,()->service.changeStatus(9L,ProductStatus.ACTIVE));
    }

    @Test void categoryNormalizationAndConflict() {
        assertEquals("electronics",Category.normalize(" ELECTRONICS "));
        assertEquals("Electronics",CatalogMapper.category(category).name());
        when(categories.existsByNormalizedName("electronics")).thenReturn(true);
        assertThrows(DuplicateCategoryException.class,()->categoryService.create(new CategoryRequest("Electronics",null)));
        when(categories.findLockedById(1L)).thenReturn(Optional.of(category));
        when(products.existsByCategory_IdAndStatusNot(1L,ProductStatus.DELETED)).thenReturn(true);
        assertThrows(CategoryInUseException.class,()->categoryService.deactivate(1L));
    }

    @Test void queryDefaultsAndValidation() {
        var params=new LinkedMultiValueMap<String,String>();
        var query=ProductQuery.parse(params);
        assertEquals(0,query.pageable().getPageNumber());
        assertEquals(10,query.pageable().getPageSize());
        assertTrue(query.pageable().getSort().getOrderFor("createdAt").isDescending());
        params.add("sortBy","price");
        params.add("sortDir","asc");
        assertTrue(ProductQuery.parse(params).pageable().getSort().getOrderFor("id").isAscending());
        params.add("minPrice","20");
        params.add("maxPrice","10");
        assertThrows(InvalidPriceRangeException.class,()->ProductQuery.parse(params));
        params.add("status","DELETED");
        assertThrows(InvalidQueryException.class,()->ProductQuery.parse(params));
    }

    private ProductRequest request(String sku) {
        return new ProductRequest("TV","description",sku,"LG",BigDecimal.TEN,1L,null);
    }
}
