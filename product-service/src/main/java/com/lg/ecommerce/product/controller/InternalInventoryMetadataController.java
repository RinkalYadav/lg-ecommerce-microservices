package com.lg.ecommerce.product.controller;
import com.lg.ecommerce.product.repository.ProductRepository;
import com.lg.ecommerce.product.exception.ProductNotFoundException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/products/internal")
public class InternalInventoryMetadataController {
    private final ProductRepository products;
    public InternalInventoryMetadataController(ProductRepository products){this.products=products;}
    public record Metadata(Long productId,Long sellerId,String status,boolean categoryActive){}
    @GetMapping("/{productId}/inventory-metadata")
    @PreAuthorize("hasAuthority('product:inventory-metadata')")
    @Transactional(readOnly=true)
    public Metadata metadata(@PathVariable long productId){
        var p=products.findById(productId).orElseThrow(ProductNotFoundException::new);
        return new Metadata(p.getId(),p.getSellerId(),p.getStatus().name(),p.getCategory().isActive());
    }
}
