package com.lg.ecommerce.product.exception;
import org.springframework.http.HttpStatus;

public class DuplicateCategoryException extends CatalogException {
    public DuplicateCategoryException() {
        super(HttpStatus.CONFLICT, "Category name already exists");
    }
}
