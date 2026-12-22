package com.lg.ecommerce.user.dto;

import com.lg.ecommerce.user.entity.UserRole;

public record CurrentUserResponse(
        Long id,
        String email,
        UserRole role,
        boolean enabled
) {
}