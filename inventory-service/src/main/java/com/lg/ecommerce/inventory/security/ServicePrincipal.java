package com.lg.ecommerce.inventory.security;

import java.util.Set;
public record ServicePrincipal(String identity,Set<String> scopes){
    public boolean has(String scope){return scopes.contains(scope);}
}
