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
import com.lg.ecommerce.user.security.JwtService;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.AccountStatusException;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;

    private final PasswordEncoder passwordEncoder;

    private final AuthenticationManager authenticationManager;

    private final JwtService jwtService;

    public UserServiceImpl(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtService jwtService) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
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

        Authentication authentication;

        try {

            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken
                            .unauthenticated(
                                    email,
                                    request.getPassword()
                            )
            );

        } catch (BadCredentialsException
                 | AccountStatusException
                 | UsernameNotFoundException exception) {

            throw new InvalidCredentialsException(
                    "Invalid email or password"
            );
        }

        UserDetails userDetails =
                (UserDetails) authentication.getPrincipal();

        String role = userDetails.getAuthorities()
                .stream()
                .map(authority -> authority.getAuthority())
                .filter(authority ->
                        authority.startsWith("ROLE_"))
                .map(authority ->
                        authority.substring(5))
                .findFirst()
                .orElseThrow(() ->
                        new IllegalStateException(
                                "User role is missing"
                        )
                );

        String accessToken = jwtService.generateToken(
                userDetails.getUsername(),
                role
        );

        return new UserLoginResponse(
                "Login successful",
                userDetails.getUsername(),
                role,
                accessToken,
                "Bearer",
                jwtService.getExpirationInSeconds()
        );
    }
}