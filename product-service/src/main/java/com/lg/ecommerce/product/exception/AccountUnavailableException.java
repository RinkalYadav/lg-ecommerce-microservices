package com.lg.ecommerce.product.exception;
import org.springframework.http.HttpStatus;

public class AccountUnavailableException extends CatalogException {
    public AccountUnavailableException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, "User Service unavailable");
    }
}
