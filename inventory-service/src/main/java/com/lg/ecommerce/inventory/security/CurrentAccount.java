package com.lg.ecommerce.inventory.security;

// The immutable identifier, role and enabled state come from User Service,
// never from request headers or the JWT's possibly stale role claim.
public record CurrentAccount(Long id, String email, String role, boolean enabled) {}
