package com.lg.ecommerce.product.controller;

import com.lg.ecommerce.product.dto.request.CategoryRequest;
import com.lg.ecommerce.product.dto.response.CategoryResponse;
import com.lg.ecommerce.product.service.CategoryService;
import com.lg.ecommerce.product.cache.PublicCatalogCache;
import com.lg.ecommerce.product.exception.InvalidQueryException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/categories")
@Tag(name="Categories")
@ApiResponses({
    @ApiResponse(responseCode="400", description="Invalid request"),
    @ApiResponse(responseCode="401", description="Invalid or missing authentication"),
    @ApiResponse(responseCode="403", description="Role or ownership violation"),
    @ApiResponse(responseCode="404", description="Resource not found"),
    @ApiResponse(responseCode="409", description="Duplicate or concurrent/state conflict"),
    @ApiResponse(responseCode="503", description="Current-account verification unavailable"),
    @ApiResponse(responseCode="500", description="Unexpected error")
})
public class CategoryController {
    private final CategoryService service;

    private final PublicCatalogCache cache;
    public CategoryController(CategoryService service, PublicCatalogCache cache) { this.service = service; this.cache = cache; }

    @PostMapping
    @Operation(summary="Create category (ADMIN)", security=@SecurityRequirement(name="bearerAuth"))
    @ApiResponse(responseCode="201", description="Category created")
    public ResponseEntity<CategoryResponse> create(@Valid @RequestBody CategoryRequest request) {
        CategoryResponse category = service.create(request);
        return ResponseEntity.created(URI.create("/api/categories/" + category.id())).body(category);
    }

    @GetMapping
    @Operation(summary="List active categories (public)")
    @ApiResponse(responseCode="200", description="Active categories")
    public List<CategoryResponse> list() { return cache.categories(); }

    @GetMapping("/admin")
    @Operation(summary="List active and inactive categories (ADMIN)", security=@SecurityRequirement(name="bearerAuth"))
    @ApiResponse(responseCode="200", description="All categories")
    public List<CategoryResponse> all() { return service.listAll(); }

    @GetMapping("/{id}")
    @Operation(summary="Retrieve active category (public)")
    @ApiResponse(responseCode="200", description="Category found")
    public CategoryResponse get(@PathVariable Long id) { return cache.category(positive(id)); }

    @PutMapping("/{id}")
    @Operation(summary="Update category (ADMIN)", security=@SecurityRequirement(name="bearerAuth"))
    @ApiResponse(responseCode="200", description="Category updated")
    public CategoryResponse update(@PathVariable Long id, @Valid @RequestBody CategoryRequest request) {
        return service.update(positive(id), request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary="Deactivate category (ADMIN)", description="Conflicts while non-deleted products reference it.", security=@SecurityRequirement(name="bearerAuth"))
    @ApiResponse(responseCode="204", description="Category deactivated")
    public ResponseEntity<Void> deactivate(@PathVariable Long id) {
        service.deactivate(positive(id));
        return ResponseEntity.noContent().build();
    }

    private static Long positive(Long id) {
        if (id == null || id <= 0) throw new InvalidQueryException("Identifier must be positive");
        return id;
    }
}
