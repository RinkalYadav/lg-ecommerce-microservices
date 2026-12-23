package com.lg.ecommerce.order.security;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
@JsonIgnoreProperties(ignoreUnknown=true)
public record CurrentAccount(Long id,String email,String role,Boolean enabled){}
