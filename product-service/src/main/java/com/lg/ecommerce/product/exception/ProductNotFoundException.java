package com.lg.ecommerce.product.exception;
import org.springframework.http.HttpStatus;

public class ProductNotFoundException extends CatalogException {
    public ProductNotFoundException() {
        super(HttpStatus.NOT_FOUND, "Product not found");
    }
}
