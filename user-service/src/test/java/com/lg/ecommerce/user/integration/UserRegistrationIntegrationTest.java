
package com.lg.ecommerce.user.integration;

import com.lg.ecommerce.user.entity.User;
import com.lg.ecommerce.user.entity.UserRole;
import com.lg.ecommerce.user.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:lg_ecommerce_user_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserRegistrationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private DataSource dataSource;

    private static final String REGISTER_URL =
            "/api/users/register";

    @BeforeEach
    void setUp() throws SQLException {

        try (Connection connection = dataSource.getConnection()) {

            String databaseUrl =
                    connection.getMetaData().getURL();

            assertTrue(
                    databaseUrl.startsWith("jdbc:h2:mem:"),
                    "Tests must run against an H2 in-memory database"
            );
        }

        userRepository.deleteAll();
    }

    private String createRequest(
            String email,
            String role,
            String password) {

        return """
                {
                    "fullName": "Rahul Sharma",
                    "email": "%s",
                    "password": "%s",
                    "phoneNumber": "9876543210",
                    "role": "%s"
                }
                """.formatted(email, password, role);
    }

    @Test
    void shouldRegisterCustomerSuccessfully()
            throws Exception {

        String request = createRequest(
                "rahul@example.com",
                "CUSTOMER",
                "SecurePass@123"
        );

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message")
                        .value("User registered successfully"))
                .andExpect(jsonPath("$.email")
                        .value("rahul@example.com"))
                .andExpect(jsonPath("$.role")
                        .value("CUSTOMER"))
                .andExpect(jsonPath("$.password")
                        .doesNotExist());

        User user = userRepository
                .findByEmail("rahul@example.com")
                .orElseThrow();

        assertEquals(UserRole.CUSTOMER, user.getRole());

        assertNotEquals(
                "SecurePass@123",
                user.getPassword()
        );

        assertTrue(passwordEncoder.matches(
                "SecurePass@123",
                user.getPassword()
        ));
    }

    @Test
    void shouldRegisterSellerSuccessfully()
            throws Exception {

        String request = createRequest(
                "seller@example.com",
                "SELLER",
                "SecurePass@123"
        );

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role")
                        .value("SELLER"))
                .andExpect(jsonPath("$.password")
                        .doesNotExist());

        User user = userRepository
                .findByEmail("seller@example.com")
                .orElseThrow();

        assertEquals(UserRole.SELLER, user.getRole());
    }

    @Test
    void shouldRejectDuplicateEmail()
            throws Exception {

        String request = createRequest(
                "rahul@example.com",
                "CUSTOMER",
                "SecurePass@123"
        );

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isCreated());

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Email is already registered"));

        assertEquals(1L, userRepository.count());
    }

    @Test
    void shouldNormalizeEmail()
            throws Exception {

        String request = createRequest(
                "RAHUL@EXAMPLE.COM",
                "CUSTOMER",
                "SecurePass@123"
        );

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email")
                        .value("rahul@example.com"));

        assertTrue(userRepository.existsByEmail(
                "rahul@example.com"
        ));

        String duplicateRequest = createRequest(
                "rahul@example.com",
                "CUSTOMER",
                "SecurePass@123"
        );

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(duplicateRequest))
                .andExpect(status().isConflict());
    }

    @Test
    void shouldRejectInvalidEmail()
            throws Exception {

        String request = createRequest(
                "invalid-email",
                "CUSTOMER",
                "SecurePass@123"
        );

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.email").exists());

        assertEquals(0L, userRepository.count());
    }

    @Test
    void shouldRejectEmptyFullName()
            throws Exception {

        String request = createRequest(
                "rahul@example.com",
                "CUSTOMER",
                "SecurePass@123"
        ).replace("Rahul Sharma", "");

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fullName").exists());

        assertEquals(0L, userRepository.count());
    }

    @Test
    void shouldRejectWeakPassword()
            throws Exception {

        String request = createRequest(
                "rahul@example.com",
                "CUSTOMER",
                "abc123"
        );

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.password").exists());

        assertEquals(0L, userRepository.count());
    }

    @Test
    void shouldRejectInvalidPhoneNumber()
            throws Exception {

        String request = createRequest(
                "rahul@example.com",
                "CUSTOMER",
                "SecurePass@123"
        ).replace("9876543210", "12345");

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.phoneNumber").exists());

        assertEquals(0L, userRepository.count());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "MANAGER"})
    void shouldRejectInvalidRole(String role)
            throws Exception {

        String request = createRequest(
                "rahul@example.com",
                role,
                "SecurePass@123"
        );

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.role").exists());

        assertEquals(0L, userRepository.count());
    }

    @Test
    void shouldRejectMalformedJson()
            throws Exception {

        String request = "{\"email\":";

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());

        assertEquals(0L, userRepository.count());
    }

    @Test
    void shouldRejectPasswordExceeding72Bytes()
            throws Exception {

        String password =
                "SecurePass@123" + "a".repeat(60);

        String request = createRequest(
                "rahul@example.com",
                "CUSTOMER",
                password
        );

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.password").exists());

        assertEquals(0L, userRepository.count());
    }

    @Test
    void shouldAcceptPasswordWithExactly72Bytes()
            throws Exception {

        String password =
                "SecurePass@123" + "a".repeat(58);

        String request = createRequest(
                "rahul@example.com",
                "CUSTOMER",
                password
        );

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isCreated());

        User user = userRepository
                .findByEmail("rahul@example.com")
                .orElseThrow();

        assertTrue(passwordEncoder.matches(
                password,
                user.getPassword()
        ));
    }

    @Test
    void shouldRegisterWithoutPhoneNumber()
            throws Exception {

        String request = """
            {
                "fullName": "Rahul Sharma",
                "email": "rahul@example.com",
                "password": "SecurePass@123",
                "role": "CUSTOMER"
            }
            """;

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isCreated());

        User user = userRepository
                .findByEmail("rahul@example.com")
                .orElseThrow();

        assertNull(user.getPhoneNumber());
    }

    @Test
    void shouldRejectMissingRequiredFields()
            throws Exception {

        String request = "{}";

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fullName").exists())
                .andExpect(jsonPath("$.email").exists())
                .andExpect(jsonPath("$.password").exists())
                .andExpect(jsonPath("$.role").exists());

        assertEquals(0L, userRepository.count());
    }

    @Test
    void shouldRejectFullNameExceeding100Characters()
            throws Exception {

        String fullName = "a".repeat(101);

        String request = createRequest(
                "rahul@example.com",
                "CUSTOMER",
                "SecurePass@123"
        ).replace("Rahul Sharma", fullName);

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fullName").exists());

        assertEquals(0L, userRepository.count());
    }
}
