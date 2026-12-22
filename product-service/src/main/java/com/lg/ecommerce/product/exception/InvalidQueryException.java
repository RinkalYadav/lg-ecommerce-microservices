package com.lg.ecommerce.product.exception;
import org.springframework.http.HttpStatus;

public class InvalidQueryException extends CatalogException {
    public InvalidQueryException(String message) {
        super(HttpStatus.BAD_REQUEST, message);
    }
}
