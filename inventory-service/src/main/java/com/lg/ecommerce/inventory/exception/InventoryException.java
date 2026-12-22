package com.lg.ecommerce.inventory.exception;

public class InventoryException extends RuntimeException {
    private final int status;
    public InventoryException(int status,String message){super(message);this.status=status;}
    public int status(){return status;}
    public static InventoryException bad(String message){return new InventoryException(400,message);}
    public static InventoryException forbidden(){return new InventoryException(403,"Access denied");}
    public static InventoryException missing(String message){return new InventoryException(404,message);}
    public static InventoryException conflict(String message){return new InventoryException(409,message);}
    public static InventoryException unavailable(String message){return new InventoryException(503,message);}
}
