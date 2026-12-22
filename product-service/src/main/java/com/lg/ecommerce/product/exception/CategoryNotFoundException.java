package com.lg.ecommerce.product.exception;
import org.springframework.http.HttpStatus;

public class CategoryNotFoundException extends CatalogException {
    public CategoryNotFoundException() {
        super(HttpStatus.NOT_FOUND, "Category not found");
    }
}
