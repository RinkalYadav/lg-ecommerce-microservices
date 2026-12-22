package com.lg.ecommerce.inventory.security;

import com.lg.ecommerce.inventory.exception.InventoryException;
import org.springframework.security.core.context.SecurityContextHolder;
public final class Actors {
    private Actors(){}
    public static Object principal(){var auth=SecurityContextHolder.getContext().getAuthentication();return auth==null?null:auth.getPrincipal();}
    public static CurrentAccount user(){if(principal() instanceof CurrentAccount a && a.enabled())return a;throw InventoryException.forbidden();}
    public static ServicePrincipal service(String scope){if(principal() instanceof ServicePrincipal s && s.has(scope))return s;throw InventoryException.forbidden();}
    public static String identity(CurrentAccount a){return "user:"+a.id();}
    public static String identity(ServicePrincipal s){return "service:"+s.identity();}
}
