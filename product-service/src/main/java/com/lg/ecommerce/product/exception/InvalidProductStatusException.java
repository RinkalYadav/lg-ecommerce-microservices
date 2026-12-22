package com.lg.ecommerce.product.exception;
import org.springframework.http.HttpStatus;

public class InvalidProductStatusException extends CatalogException {
    public InvalidProductStatusException() {
        super(HttpStatus.BAD_REQUEST, "Status must be ACTIVE or INACTIVE");
    }
}
