package com.lg.ecommerce.cart.exception;

public class CartException extends RuntimeException {
    private final int status;
    public CartException(int status,String message){super(message);this.status=status;}
    public int status(){return status;}
    public static CartException bad(String message){return new CartException(400,message);}
    public static CartException forbidden(){return new CartException(403,"Access denied");}
    public static CartException missing(String message){return new CartException(404,message);}
    public static CartException conflict(String message){return new CartException(409,message);}
    public static CartException unavailable(String message){return new CartException(503,message);}
}
