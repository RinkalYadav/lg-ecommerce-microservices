package com.lg.ecommerce.inventory.client;

public record ProductMetadata(Long productId,Long sellerId,String status,Boolean categoryActive){
    public boolean visible(){return "ACTIVE".equals(status)&&Boolean.TRUE.equals(categoryActive);}
    public boolean deleted(){return "DELETED".equals(status);}
}
