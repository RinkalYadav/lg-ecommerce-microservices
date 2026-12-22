package com.lg.ecommerce.product.exception;
import org.springframework.http.HttpStatus;

public class InvalidPriceRangeException extends CatalogException {
    public InvalidPriceRangeException() {
        super(HttpStatus.BAD_REQUEST, "Invalid price range");
    }
}
