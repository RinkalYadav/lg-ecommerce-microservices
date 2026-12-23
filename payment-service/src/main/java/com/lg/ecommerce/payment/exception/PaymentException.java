package com.lg.ecommerce.payment.exception;

public class PaymentException extends RuntimeException {
    private final int status;
    public PaymentException(int status,String message){super(message);this.status=status;}
    public int status(){return status;}
    public static PaymentException bad(String message){return new PaymentException(400,message);}
    public static PaymentException forbidden(){return new PaymentException(403,"Access denied");}
    public static PaymentException missing(String message){return new PaymentException(404,message);}
    public static PaymentException conflict(String message){return new PaymentException(409,message);}
    public static PaymentException unavailable(String message){return new PaymentException(503,message);}
}
