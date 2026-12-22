package com.lg.ecommerce.product.exception;
import org.springframework.http.HttpStatus;

public class DuplicateSkuException extends CatalogException {
    public DuplicateSkuException() {
        super(HttpStatus.CONFLICT, "SKU already exists for this seller");
    }
}
