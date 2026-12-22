package com.lg.ecommerce.product.security;

import com.lg.ecommerce.product.exception.AccountInvalidException;
import org.springframework.security.core.context.SecurityContextHolder;

public final class AuthenticatedAccount {
    private AuthenticatedAccount() {}
    public static CurrentAccount require() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()
                || !(auth.getPrincipal() instanceof CurrentAccount account) || !account.enabled()) {
            throw new AccountInvalidException();
        }
        return account;
    }
}
