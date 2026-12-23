package com.lg.ecommerce.order.security;

public record CustomerPrincipal(long id,String bearerToken){
    @Override public String toString(){return "VerifiedCustomer";}
}
