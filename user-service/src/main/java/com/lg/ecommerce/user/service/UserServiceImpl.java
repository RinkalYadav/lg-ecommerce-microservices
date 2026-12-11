package com.lg.ecommerce.user.service;

import com.lg.ecommerce.user.dto.UserRegistrationRequest;
import com.lg.ecommerce.user.dto.UserRegistrationResponse;
import com.lg.ecommerce.user.dto.UserLoginRequest;
import com.lg.ecommerce.user.dto.UserLoginResponse;
import com.lg.ecommerce.user.entity.User;
import com.lg.ecommerce.user.entity.UserRole;
import com.lg.ecommerce.user.exception.DuplicateEmailException;
import com.lg.ecommerce.user.exception.InvalidCredentialsException;
import com.lg.ecommerce.user.repository.UserRepository;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String dummyPasswordHash;

    public UserServiceImpl(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.dummyPasswordHash =
                passwordEncoder.encode("dummy-password");
    }

    // User Registration
    @Override
    @Transactional
    public UserRegistrationResponse registerUser(
            UserRegistrationRequest request) {

        UserRole role = UserRole.valueOf(request.getRole());

        if (role == UserRole.ADMIN) {
            throw new IllegalArgumentException(
                    "ADMIN registration is not allowed"
            );
        }

        String email = request.getEmail()
                .trim()
                .toLowerCase(Locale.ROOT);

        if (userRepository.existsByEmail(email)) {
            throw new DuplicateEmailException(
                    "Email is already registered"
            );
        }

        User user = new User();

        user.setFullName(request.getFullName().trim());
        user.setEmail(email);

        user.setPassword(
                passwordEncoder.encode(request.getPassword())
        );

        user.setPhoneNumber(request.getPhoneNumber());
        user.setRole(role);
        user.setEnabled(true);

        User savedUser = userRepository.save(user);

        return new UserRegistrationResponse(
                "User registered successfully",
                savedUser.getEmail(),
                savedUser.getRole().name()
        );
    }

    // User Login
    @Override
    @Transactional(readOnly = true)
    public UserLoginResponse loginUser(
            UserLoginRequest request) {

        String email = request.getEmail()
                .trim()
                .toLowerCase(Locale.ROOT);

        User user = userRepository
                .findByEmail(email)
                .orElse(null);

        String storedPasswordHash = user == null
                ? dummyPasswordHash
                : user.getPassword();

        boolean passwordMatches = passwordEncoder.matches(
                request.getPassword(),
                storedPasswordHash
        );

        if (user == null
                || !passwordMatches
                || !user.isEnabled()) {

            throw new InvalidCredentialsException(
                    "Invalid email or password"
            );
        }

        return new UserLoginResponse(
                "Login successful",
                user.getEmail(),
                user.getRole().name()
        );
    }
}