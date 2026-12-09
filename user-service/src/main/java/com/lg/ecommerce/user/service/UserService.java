package com.lg.ecommerce.user.service;

import com.lg.ecommerce.user.dto.UserRegistrationRequest;
import com.lg.ecommerce.user.dto.UserRegistrationResponse;

public interface UserService {
    UserRegistrationResponse registerUser(
            UserRegistrationRequest request);
}
