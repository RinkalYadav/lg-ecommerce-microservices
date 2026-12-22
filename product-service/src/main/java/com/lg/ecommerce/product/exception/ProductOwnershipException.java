package com.lg.ecommerce.product.exception;
import org.springframework.http.HttpStatus;

public class ProductOwnershipException extends CatalogException {
    public ProductOwnershipException() {
        super(HttpStatus.FORBIDDEN, "Access denied");
    }
}
