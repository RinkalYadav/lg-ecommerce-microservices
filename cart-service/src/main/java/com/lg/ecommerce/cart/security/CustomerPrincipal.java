package com.lg.ecommerce.cart.security;

public record CustomerPrincipal(long id,String bearerToken){
    @Override public String toString(){return "VerifiedCustomer";}
}
