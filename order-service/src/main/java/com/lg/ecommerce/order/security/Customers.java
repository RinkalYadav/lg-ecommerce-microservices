package com.lg.ecommerce.order.security;

import com.lg.ecommerce.order.exception.OrderException;
import org.springframework.security.core.context.SecurityContextHolder;
public final class Customers{
    private Customers(){}
    public static CustomerPrincipal current(){
        var auth=SecurityContextHolder.getContext().getAuthentication();
        if(auth!=null&&auth.isAuthenticated()&&auth.getPrincipal() instanceof CustomerPrincipal c)return c;
        throw OrderException.forbidden();
    }
}
