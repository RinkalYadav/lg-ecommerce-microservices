package com.lg.ecommerce.cart.mapper;

import com.lg.ecommerce.cart.entity.*;
import com.lg.ecommerce.cart.service.CartSnapshot;
import com.lg.ecommerce.cart.dto.response.ItemMutationResponse;
import java.math.BigDecimal;
public final class CartMapper{
    private CartMapper(){}
    public static CartSnapshot.Item snapshot(CartItem i){return new CartSnapshot.Item(i.getId(),i.getProductId(),i.getSellerId(),i.getProductName(),i.getSku(),i.getQuantity(),i.getUnitPriceSnapshot(),i.getCurrency());}
    public static CartSnapshot snapshot(Cart c){return new CartSnapshot(c.getId(),c.getVersion(),c.getItems().stream().map(CartMapper::snapshot).sorted(java.util.Comparator.comparing(CartSnapshot.Item::itemId)).toList());}
    public static ItemMutationResponse mutation(Cart c,CartItem i){return new ItemMutationResponse(i.getId(),i.getProductId(),i.getProductName(),i.getSellerId(),i.getQuantity(),i.getUnitPriceSnapshot(),i.getUnitPriceSnapshot().multiply(BigDecimal.valueOf(i.getQuantity())),i.getCurrency(),true,c.getVersion());}
}
