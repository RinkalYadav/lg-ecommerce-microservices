package com.lg.ecommerce.product.controller;

import com.lg.ecommerce.product.dto.request.*;
import com.lg.ecommerce.product.dto.response.*;
import com.lg.ecommerce.product.service.ProductService;
import com.lg.ecommerce.product.cache.PublicCatalogCache;
import com.lg.ecommerce.product.exception.InvalidQueryException;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import java.net.URI;

@RestController
@RequestMapping("/api/products")
@Tag(name="Products")
@ApiResponses({
    @ApiResponse(responseCode="400", description="Invalid request"),
    @ApiResponse(responseCode="401", description="Invalid or missing authentication"),
    @ApiResponse(responseCode="403", description="Role or ownership violation"),
    @ApiResponse(responseCode="404", description="Resource not found"),
    @ApiResponse(responseCode="409", description="Duplicate or concurrent/state conflict"),
    @ApiResponse(responseCode="503", description="Current-account verification unavailable"),
    @ApiResponse(responseCode="500", description="Unexpected error")
})
public class ProductController {
    private final ProductService service;

    private final PublicCatalogCache cache;
    public ProductController(ProductService service, PublicCatalogCache cache) { this.service = service; this.cache = cache; }

    @GetMapping("/test")
    @Operation(summary="Authenticated service verification", security=@SecurityRequirement(name="bearerAuth"))
    @ApiResponse(responseCode="200", description="Product Service is running")
    public Map<String, String> test() { return Map.of("message", "Product Service is running"); }

    @PostMapping
    @Operation(summary="Create product (SELLER)", description="Ownership and INR currency are set by the server.", security=@SecurityRequirement(name="bearerAuth"))
    @ApiResponse(responseCode="201", description="Product created")
    public ResponseEntity<ProductResponse> create(@Valid @RequestBody ProductRequest request) {
        ProductResponse product = service.create(request);
        return ResponseEntity.created(URI.create("/api/products/" + product.id())).body(product);
    }

    @GetMapping
    @Operation(summary="Browse active products in active categories")
    @ApiResponse(responseCode="200", description="Paginated public catalog")
    @Parameters({
    @Parameter(name="keyword", in=ParameterIn.QUERY, description="Case-insensitive partial match of name, description, brand or SKU; max 200", schema=@Schema(example="television")),
    @Parameter(name="categoryId", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="1", example="1")),
    @Parameter(name="brand", in=ParameterIn.QUERY, schema=@Schema(example="LG")),
    @Parameter(name="minPrice", in=ParameterIn.QUERY, description="Inclusive, non-negative", schema=@Schema(type="number", minimum="0", example="10000")),
    @Parameter(name="maxPrice", in=ParameterIn.QUERY, description="Inclusive, at least minPrice", schema=@Schema(type="number", example="50000")),
    @Parameter(name="sellerId", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="1")),
    @Parameter(name="page", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="0", defaultValue="0")),
    @Parameter(name="size", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="1", maximum="100", defaultValue="10")),
    @Parameter(name="sortBy", in=ParameterIn.QUERY, schema=@Schema(allowableValues={"id","name","price","brand","createdAt","updatedAt"}, defaultValue="createdAt")),
    @Parameter(name="sortDir", in=ParameterIn.QUERY, schema=@Schema(allowableValues={"asc","desc"}, defaultValue="desc"))
})
    public PageResponse<ProductResponse> list(@Parameter(hidden=true) @RequestParam MultiValueMap<String,String> params) {
        return cache.catalog(ProductQuery.parse(params));
    }

    @GetMapping("/search")
    @Operation(summary="Search active products (public)")
    @ApiResponse(responseCode="200", description="Search results")
    @Parameters({
    @Parameter(name="keyword", in=ParameterIn.QUERY, description="Case-insensitive partial match of name, description, brand or SKU; max 200", schema=@Schema(example="television")),
    @Parameter(name="categoryId", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="1", example="1")),
    @Parameter(name="brand", in=ParameterIn.QUERY, schema=@Schema(example="LG")),
    @Parameter(name="minPrice", in=ParameterIn.QUERY, description="Inclusive, non-negative", schema=@Schema(type="number", minimum="0", example="10000")),
    @Parameter(name="maxPrice", in=ParameterIn.QUERY, description="Inclusive, at least minPrice", schema=@Schema(type="number", example="50000")),
    @Parameter(name="sellerId", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="1")),
    @Parameter(name="page", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="0", defaultValue="0")),
    @Parameter(name="size", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="1", maximum="100", defaultValue="10")),
    @Parameter(name="sortBy", in=ParameterIn.QUERY, schema=@Schema(allowableValues={"id","name","price","brand","createdAt","updatedAt"}, defaultValue="createdAt")),
    @Parameter(name="sortDir", in=ParameterIn.QUERY, schema=@Schema(allowableValues={"asc","desc"}, defaultValue="desc"))
})
    public PageResponse<ProductResponse> search(@Parameter(hidden=true) @RequestParam MultiValueMap<String,String> params) {
        return cache.catalog(ProductQuery.parse(params));
    }

    @GetMapping("/my-products")
    @Operation(summary="List own active and inactive products (SELLER)", security=@SecurityRequirement(name="bearerAuth"))
    @ApiResponse(responseCode="200", description="Own products")
    @Parameters({
    @Parameter(name="keyword", in=ParameterIn.QUERY, description="Case-insensitive partial match of name, description, brand or SKU; max 200", schema=@Schema(example="television")),
    @Parameter(name="categoryId", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="1", example="1")),
    @Parameter(name="brand", in=ParameterIn.QUERY, schema=@Schema(example="LG")),
    @Parameter(name="minPrice", in=ParameterIn.QUERY, description="Inclusive, non-negative", schema=@Schema(type="number", minimum="0", example="10000")),
    @Parameter(name="maxPrice", in=ParameterIn.QUERY, description="Inclusive, at least minPrice", schema=@Schema(type="number", example="50000")),
    @Parameter(name="sellerId", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="1")),
    @Parameter(name="page", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="0", defaultValue="0")),
    @Parameter(name="size", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="1", maximum="100", defaultValue="10")),
    @Parameter(name="sortBy", in=ParameterIn.QUERY, schema=@Schema(allowableValues={"id","name","price","brand","createdAt","updatedAt"}, defaultValue="createdAt")),
    @Parameter(name="sortDir", in=ParameterIn.QUERY, schema=@Schema(allowableValues={"asc","desc"}, defaultValue="desc"))
})
    public PageResponse<ProductResponse> mine(@Parameter(hidden=true) @RequestParam MultiValueMap<String,String> params) {
        return service.mine(ProductQuery.parse(params));
    }

    @GetMapping("/admin")
    @Operation(summary="List all product statuses, including deleted (ADMIN)", security=@SecurityRequirement(name="bearerAuth"))
    @ApiResponse(responseCode="200", description="Administrative catalog")
    @Parameters({
    @Parameter(name="keyword", in=ParameterIn.QUERY, description="Case-insensitive partial match of name, description, brand or SKU; max 200", schema=@Schema(example="television")),
    @Parameter(name="categoryId", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="1", example="1")),
    @Parameter(name="brand", in=ParameterIn.QUERY, schema=@Schema(example="LG")),
    @Parameter(name="minPrice", in=ParameterIn.QUERY, description="Inclusive, non-negative", schema=@Schema(type="number", minimum="0", example="10000")),
    @Parameter(name="maxPrice", in=ParameterIn.QUERY, description="Inclusive, at least minPrice", schema=@Schema(type="number", example="50000")),
    @Parameter(name="sellerId", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="1")),
    @Parameter(name="page", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="0", defaultValue="0")),
    @Parameter(name="size", in=ParameterIn.QUERY, schema=@Schema(type="integer", minimum="1", maximum="100", defaultValue="10")),
    @Parameter(name="sortBy", in=ParameterIn.QUERY, schema=@Schema(allowableValues={"id","name","price","brand","createdAt","updatedAt"}, defaultValue="createdAt")),
    @Parameter(name="sortDir", in=ParameterIn.QUERY, schema=@Schema(allowableValues={"asc","desc"}, defaultValue="desc"))
})
    public PageResponse<ProductResponse> all(@Parameter(hidden=true) @RequestParam MultiValueMap<String,String> params) {
        return service.all(ProductQuery.parse(params));
    }

    @GetMapping("/{id}")
    @Operation(summary="Retrieve active product (public)")
    @ApiResponse(responseCode="200", description="Product found")
    public ProductResponse get(@PathVariable Long id, @RequestHeader(name = "Cache-Control", required = false) String cacheControl) {
        boolean authoritative = cacheControl != null && java.util.Arrays.stream(cacheControl.split(","))
                .map(String::strip).anyMatch(value -> value.equalsIgnoreCase("no-cache") || value.equalsIgnoreCase("no-store"));
        return cache.product(positive(id), authoritative);
    }

    @PutMapping("/{id}")
    @Operation(summary="Update product (owning SELLER)", description="Cannot update ownership, currency, status or timestamps.", security=@SecurityRequirement(name="bearerAuth"))
    @ApiResponse(responseCode="200", description="Product updated")
    public ProductResponse update(@PathVariable Long id, @Valid @RequestBody ProductRequest request) {
        return service.update(positive(id), request);
    }

    @PatchMapping("/{id}/status")
    @Operation(summary="Set ACTIVE or INACTIVE (owning SELLER or ADMIN)", description="Deleted products cannot be restored.", security=@SecurityRequirement(name="bearerAuth"))
    @ApiResponse(responseCode="200", description="Status updated")
    public ProductResponse changeStatus(@PathVariable Long id, @Valid @RequestBody ProductStatusRequest request) {
        return service.changeStatus(positive(id), request.status());
    }

    @DeleteMapping("/{id}")
    @Operation(summary="Soft-delete product (owning SELLER or ADMIN)", security=@SecurityRequirement(name="bearerAuth"))
    @ApiResponse(responseCode="204", description="Product deleted")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(positive(id));
        return ResponseEntity.noContent().build();
    }

    private static Long positive(Long id) {
        if (id == null || id <= 0) throw new InvalidQueryException("Identifier must be positive");
        return id;
    }
}
