package com.lg.ecommerce.user.service;

import com.lg.ecommerce.user.dto.UserLoginRequest;
import com.lg.ecommerce.user.dto.UserLoginResponse;
import com.lg.ecommerce.user.dto.UserRegistrationRequest;
import com.lg.ecommerce.user.dto.UserRegistrationResponse;

public interface UserService {
    UserRegistrationResponse registerUser(
            UserRegistrationRequest request);

    UserLoginResponse loginUser(
            UserLoginRequest request
    );
}
