package com.lg.ecommerce.payment.security;
public record CustomerPrincipal(long id,String bearerToken,String role){@Override public String toString(){return "VerifiedAccount";}}
