package com.lg.ecommerce.product.exception;
import org.springframework.http.HttpStatus;

public class InactiveCategoryException extends CatalogException {
    public InactiveCategoryException() {
        super(HttpStatus.BAD_REQUEST, "Category is inactive");
    }
}
