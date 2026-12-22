package com.lg.ecommerce.cart.service.impl;

import com.lg.ecommerce.cart.mapper.CartMapper;
import com.lg.ecommerce.cart.repository.CartRepository;
import com.lg.ecommerce.cart.service.CartSnapshot;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.util.Objects;
@Service
public class CartReader {
    private final CartRepository carts;
    public CartReader(CartRepository carts){this.carts=carts;}
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public CartSnapshot snapshot(long customerId){return carts.findByCustomerId(customerId).map(CartMapper::snapshot).orElseGet(CartSnapshot::empty);}
    @Transactional(readOnly=true)
    public boolean unchanged(long customerId,CartSnapshot expected){
        var current=carts.findByCustomerId(customerId);
        return current.isEmpty()?expected.cartId()==null:Objects.equals(current.get().getId(),expected.cartId())&&Objects.equals(current.get().getVersion(),expected.version());
    }
}
