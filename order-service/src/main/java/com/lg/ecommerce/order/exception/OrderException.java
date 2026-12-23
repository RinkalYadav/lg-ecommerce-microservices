package com.lg.ecommerce.order.exception;

public class OrderException extends RuntimeException {
    private final int status;
    public OrderException(int status,String message){super(message);this.status=status;}
    public int status(){return status;}
    public static OrderException bad(String message){return new OrderException(400,message);}
    public static OrderException forbidden(){return new OrderException(403,"Access denied");}
    public static OrderException missing(String message){return new OrderException(404,message);}
    public static OrderException conflict(String message){return new OrderException(409,message);}
    public static OrderException unavailable(String message){return new OrderException(503,message);}
}
