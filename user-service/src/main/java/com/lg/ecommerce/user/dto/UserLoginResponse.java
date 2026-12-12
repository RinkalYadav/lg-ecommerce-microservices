package com.lg.ecommerce.user.dto;

public class UserLoginResponse {

    private final String message;

    private final String email;

    private final String role;

    private final String accessToken;

    private final String tokenType;

    private final long expiresIn;

    public UserLoginResponse(
            String message,
            String email,
            String role,
            String accessToken,
            String tokenType,
            long expiresIn) {

        this.message = message;
        this.email = email;
        this.role = role;
        this.accessToken = accessToken;
        this.tokenType = tokenType;
        this.expiresIn = expiresIn;
    }

    public String getMessage() {
        return message;
    }

    public String getEmail() {
        return email;
    }

    public String getRole() {
        return role;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public String getTokenType() {
        return tokenType;
    }

    public long getExpiresIn() {
        return expiresIn;
    }
}