package com.lg.ecommerce.cart.security;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
@JsonIgnoreProperties(ignoreUnknown=true)
public record CurrentAccount(Long id,String email,String role,Boolean enabled){}
