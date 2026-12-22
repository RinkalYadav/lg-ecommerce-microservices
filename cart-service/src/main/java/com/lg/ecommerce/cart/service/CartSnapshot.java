package com.lg.ecommerce.cart.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
public record CartSnapshot(Long cartId,Long version,List<Item> items){
    public static CartSnapshot empty(){return new CartSnapshot(null,null,List.of());}
    public record Item(Long itemId,Long productId,Long sellerId,String productName,String sku,int quantity,BigDecimal unitPriceSnapshot,String currency){}
    public Optional<Item> byProduct(long id){return items.stream().filter(i->i.productId()==id).findFirst();}
    public Optional<Item> byId(long id){return items.stream().filter(i->i.itemId()==id).findFirst();}
    public long totalQuantity(){return items.stream().mapToLong(Item::quantity).sum();}
}
