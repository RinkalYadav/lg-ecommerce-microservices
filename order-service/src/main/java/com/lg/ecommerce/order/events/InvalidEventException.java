package com.lg.ecommerce.order.events;

/** Permanent wire/identity failure. Do not include untrusted payloads in errors. */
public class InvalidEventException extends RuntimeException {
    public InvalidEventException(String message){super(message);}
}
