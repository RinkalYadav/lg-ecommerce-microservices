
package com.lg.ecommerce.user.service;

import com.lg.ecommerce.user.dto.UserRegistrationRequest;
import com.lg.ecommerce.user.dto.UserRegistrationResponse;
import com.lg.ecommerce.user.entity.User;
import com.lg.ecommerce.user.entity.UserRole;
import com.lg.ecommerce.user.exception.DuplicateEmailException;
import com.lg.ecommerce.user.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;

    private PasswordEncoder passwordEncoder;

    private UserServiceImpl userService;

    @BeforeEach
    void setUp() {

        passwordEncoder = new BCryptPasswordEncoder();

        userService = new UserServiceImpl(
                userRepository,
                passwordEncoder
        );
    }

    private UserRegistrationRequest createRequest() {

        UserRegistrationRequest request =
                new UserRegistrationRequest();

        request.setFullName("Rahul Sharma");
        request.setEmail("RAHUL@EXAMPLE.COM");
        request.setPassword("SecurePass@123");
        request.setPhoneNumber("9876543210");
        request.setRole("CUSTOMER");

        return request;
    }

    @Test
    void shouldRegisterCustomerSuccessfully() {

        UserRegistrationRequest request = createRequest();

        when(userRepository.existsByEmail("rahul@example.com"))
                .thenReturn(false);

        when(userRepository.save(any(User.class)))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));

        UserRegistrationResponse response =
                userService.registerUser(request);

        assertEquals(
                "User registered successfully",
                response.getMessage()
        );

        assertEquals(
                "rahul@example.com",
                response.getEmail()
        );

        assertEquals("CUSTOMER", response.getRole());

        ArgumentCaptor<User> captor =
                ArgumentCaptor.forClass(User.class);

        verify(userRepository).save(captor.capture());

        User savedUser = captor.getValue();

        assertEquals(UserRole.CUSTOMER, savedUser.getRole());

        assertEquals(
                "rahul@example.com",
                savedUser.getEmail()
        );

        assertNotEquals(
                request.getPassword(),
                savedUser.getPassword()
        );

        assertTrue(passwordEncoder.matches(
                request.getPassword(),
                savedUser.getPassword()
        ));
    }

    @Test
    void shouldRegisterSellerSuccessfully() {

        UserRegistrationRequest request = createRequest();

        request.setRole("SELLER");

        when(userRepository.existsByEmail("rahul@example.com"))
                .thenReturn(false);

        when(userRepository.save(any(User.class)))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));

        UserRegistrationResponse response =
                userService.registerUser(request);

        assertEquals("SELLER", response.getRole());

        ArgumentCaptor<User> captor =
                ArgumentCaptor.forClass(User.class);

        verify(userRepository).save(captor.capture());

        assertEquals(
                UserRole.SELLER,
                captor.getValue().getRole()
        );
    }

    @Test
    void shouldRejectDuplicateEmail() {

        UserRegistrationRequest request = createRequest();

        when(userRepository.existsByEmail("rahul@example.com"))
                .thenReturn(true);

        DuplicateEmailException exception =
                assertThrows(
                        DuplicateEmailException.class,
                        () -> userService.registerUser(request)
                );

        assertEquals(
                "Email is already registered",
                exception.getMessage()
        );

        verify(userRepository, never())
                .save(any(User.class));
    }
}
