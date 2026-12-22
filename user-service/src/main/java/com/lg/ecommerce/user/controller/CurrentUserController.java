package com.lg.ecommerce.user.controller;

import com.lg.ecommerce.user.dto.CurrentUserResponse;
import com.lg.ecommerce.user.entity.User;
import com.lg.ecommerce.user.repository.UserRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CurrentUserController {

    private final UserRepository userRepository;

    public CurrentUserController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @GetMapping("/api/users/me")
    public ResponseEntity<CurrentUserResponse> me(
            Authentication authentication) {

        if (authentication == null ||
                !authentication.isAuthenticated()) {

            return ResponseEntity.status(401).build();
        }

        User user = userRepository
                .findByEmail(authentication.getName())
                .filter(User::isEnabled)
                .orElse(null);

        if (user == null) {
            return ResponseEntity.status(401).build();
        }

        return ResponseEntity.ok(
                new CurrentUserResponse(
                        user.getId(),
                        user.getEmail(),
                        user.getRole(),
                        user.isEnabled()
                )
        );
    }
}