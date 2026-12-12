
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
import com.lg.ecommerce.user.dto.UserLoginRequest;
import com.lg.ecommerce.user.dto.UserLoginResponse;
import com.lg.ecommerce.user.exception.InvalidCredentialsException;

import java.util.Optional;
import com.lg.ecommerce.user.security.CustomUserDetailsService;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import com.lg.ecommerce.user.security.JwtService;
import io.jsonwebtoken.Claims;
@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;

    private PasswordEncoder passwordEncoder;

    private UserServiceImpl userService;
    private JwtService jwtService;

    @BeforeEach
    void setUp() {

        passwordEncoder = new BCryptPasswordEncoder();

        CustomUserDetailsService userDetailsService =
                new CustomUserDetailsService(userRepository);

        DaoAuthenticationProvider authenticationProvider =
                new DaoAuthenticationProvider(userDetailsService);

        authenticationProvider.setPasswordEncoder(
                passwordEncoder
        );

        AuthenticationManager authenticationManager =
                new ProviderManager(authenticationProvider);

        jwtService = new JwtService(
                "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
                900000,
                "lg-ecommerce-user-service"
        );

        userService = new UserServiceImpl(
                userRepository,
                passwordEncoder,
                authenticationManager,
                jwtService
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


    private UserLoginRequest createLoginRequest(
            String email,
            String password) {

        UserLoginRequest request = new UserLoginRequest();

        request.setEmail(email);
        request.setPassword(password);

        return request;
    }

    private User createRegisteredUser(
            UserRole role,
            boolean enabled) {

        User user = new User();

        user.setEmail("rahul@example.com");

        user.setPassword(
                passwordEncoder.encode("SecurePass@123")
        );

        user.setRole(role);
        user.setEnabled(enabled);

        return user;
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


    @Test
    void shouldLoginCustomerSuccessfully() {

        User user = createRegisteredUser(
                UserRole.CUSTOMER, true
        );

        when(userRepository.findByEmail("rahul@example.com"))
                .thenReturn(Optional.of(user));

        UserLoginResponse response = userService.loginUser(
                createLoginRequest(
                        "rahul@example.com",
                        "SecurePass@123"
                )
        );

        assertEquals("Login successful", response.getMessage());
        assertEquals("rahul@example.com", response.getEmail());
        assertEquals("CUSTOMER", response.getRole());

        assertNotNull(response.getAccessToken());

        assertEquals("Bearer", response.getTokenType());

        assertEquals(900L, response.getExpiresIn());

        Claims claims = jwtService.validateToken(
                response.getAccessToken()
        );

        assertEquals(
                "rahul@example.com",
                claims.getSubject()
        );

        assertEquals(
                "CUSTOMER",
                claims.get("role", String.class)
        );

        verify(userRepository).findByEmail("rahul@example.com");
        verifyNoMoreInteractions(userRepository);
    }

    @Test
    void shouldLoginSellerSuccessfully() {

        User user = createRegisteredUser(
                UserRole.SELLER, true
        );

        when(userRepository.findByEmail("rahul@example.com"))
                .thenReturn(Optional.of(user));

        UserLoginResponse response = userService.loginUser(
                createLoginRequest(
                        "rahul@example.com",
                        "SecurePass@123"
                )
        );

        assertEquals("SELLER", response.getRole());

        assertNotNull(response.getAccessToken());

        assertEquals("Bearer", response.getTokenType());

        assertEquals(900L, response.getExpiresIn());

        Claims claims = jwtService.validateToken(
                response.getAccessToken()
        );

        assertEquals(
                "SELLER",
                claims.get("role", String.class)
        );

        verify(userRepository).findByEmail("rahul@example.com");
        verifyNoMoreInteractions(userRepository);
    }

    @Test
    void shouldRejectIncorrectPassword() {

        User user = createRegisteredUser(
                UserRole.CUSTOMER, true
        );

        when(userRepository.findByEmail("rahul@example.com"))
                .thenReturn(Optional.of(user));

        InvalidCredentialsException exception = assertThrows(
                InvalidCredentialsException.class,
                () -> userService.loginUser(
                        createLoginRequest(
                                "rahul@example.com",
                                "WrongPassword@123"
                        )
                )
        );

        assertEquals(
                "Invalid email or password",
                exception.getMessage()
        );

        verify(userRepository).findByEmail("rahul@example.com");
        verifyNoMoreInteractions(userRepository);
    }

    @Test
    void shouldRejectUnregisteredEmail() {

        when(userRepository.findByEmail("unknown@example.com"))
                .thenReturn(Optional.empty());

        InvalidCredentialsException exception = assertThrows(
                InvalidCredentialsException.class,
                () -> userService.loginUser(
                        createLoginRequest(
                                "unknown@example.com",
                                "SecurePass@123"
                        )
                )
        );

        assertEquals(
                "Invalid email or password",
                exception.getMessage()
        );

        verify(userRepository).findByEmail("unknown@example.com");
        verifyNoMoreInteractions(userRepository);
    }

    @Test
    void shouldRejectDisabledAccount() {

        User user = createRegisteredUser(
                UserRole.CUSTOMER, false
        );

        when(userRepository.findByEmail("rahul@example.com"))
                .thenReturn(Optional.of(user));

        InvalidCredentialsException exception = assertThrows(
                InvalidCredentialsException.class,
                () -> userService.loginUser(
                        createLoginRequest(
                                "rahul@example.com",
                                "SecurePass@123"
                        )
                )
        );

        assertEquals(
                "Invalid email or password",
                exception.getMessage()
        );

        verify(userRepository).findByEmail("rahul@example.com");
        verifyNoMoreInteractions(userRepository);
    }

    @Test
    void shouldNormalizeEmailBeforeLogin() {

        User user = createRegisteredUser(
                UserRole.CUSTOMER, true
        );

        when(userRepository.findByEmail("rahul@example.com"))
                .thenReturn(Optional.of(user));

        UserLoginResponse response = userService.loginUser(
                createLoginRequest(
                        " RAHUL@EXAMPLE.COM ",
                        "SecurePass@123"
                )
        );

        assertEquals("rahul@example.com", response.getEmail());

        verify(userRepository).findByEmail("rahul@example.com");
        verifyNoMoreInteractions(userRepository);
    }

}
