package com.lg.ecommerce.product.exception;
import org.springframework.http.HttpStatus;

public class AccountInvalidException extends CatalogException {
    public AccountInvalidException() {
        super(HttpStatus.UNAUTHORIZED, "Invalid or expired access token");
    }
}
