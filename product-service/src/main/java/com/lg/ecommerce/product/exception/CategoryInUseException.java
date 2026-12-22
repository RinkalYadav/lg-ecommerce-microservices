package com.lg.ecommerce.product.exception;
import org.springframework.http.HttpStatus;

public class CategoryInUseException extends CatalogException {
    public CategoryInUseException() {
        super(HttpStatus.CONFLICT, "Category is referenced by non-deleted products");
    }
}
