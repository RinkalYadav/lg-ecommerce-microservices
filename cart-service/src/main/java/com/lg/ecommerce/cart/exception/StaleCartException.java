package com.lg.ecommerce.cart.exception;

public class StaleCartException extends CartException {
    public StaleCartException(){super(409,"Cart changed; retrieve the latest version and retry");}
}
