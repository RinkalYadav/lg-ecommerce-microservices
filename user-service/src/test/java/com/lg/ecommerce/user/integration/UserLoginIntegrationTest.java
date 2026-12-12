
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

import javax.sql.DataSource;

import java.sql.Connection;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:lg_ecommerce_login_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.cloud.config.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserLoginIntegrationTest {

    private static final String LOGIN_URL =
            "/api/users/login";

    private static final String EMAIL =
            "rahul@example.com";

    private static final String PASSWORD =
            "SecurePass@123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void setUp() throws SQLException {

        try (Connection connection =
                     dataSource.getConnection()) {

            String databaseUrl =
                    connection.getMetaData().getURL();

            assertTrue(
                    databaseUrl.equals(
                            "jdbc:h2:mem:lg_ecommerce_login_test"
                    ) || databaseUrl.startsWith(
                            "jdbc:h2:mem:lg_ecommerce_login_test;"
                    ),
                    "Tests must use the intended H2 database"
            );
        }

        userRepository.deleteAll();
    }

    private User createUser(
            UserRole role,
            boolean enabled) {

        User user = new User();

        user.setFullName("Rahul Sharma");
        user.setEmail(EMAIL);
        user.setPassword(passwordEncoder.encode(PASSWORD));
        user.setPhoneNumber("9876543210");
        user.setRole(role);
        user.setEnabled(enabled);

        return userRepository.save(user);
    }

    private String createRequest(
            String email,
            String password) {

        return """
                {
                    "email": "%s",
                    "password": "%s"
                }
                """.formatted(email, password);
    }

    @Test
    void shouldLoginCustomerSuccessfully()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRequest(EMAIL, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message")
                        .value("Login successful"))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.secret").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void shouldLoginSellerSuccessfully()
            throws Exception {

        createUser(UserRole.SELLER, true);

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRequest(EMAIL, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("SELLER"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.secret").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void shouldRejectIncorrectPassword()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRequest(
                                EMAIL, "WrongPassword@123"
                        )))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json("""
                        {"message":"Invalid email or password"}
                        """))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.tokenType").doesNotExist())
                .andExpect(jsonPath("$.expiresIn").doesNotExist());
    }

    @Test
    void shouldRejectUnregisteredEmail()
            throws Exception {

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRequest(
                                "unknown@example.com", PASSWORD
                        )))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json("""
                        {"message":"Invalid email or password"}
                        """))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.tokenType").doesNotExist())
                .andExpect(jsonPath("$.expiresIn").doesNotExist());
    }

    @Test
    void shouldRejectDisabledAccount()
            throws Exception {

        createUser(UserRole.CUSTOMER, false);

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRequest(EMAIL, PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(content().json("""
                        {"message":"Invalid email or password"}
                        """))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.tokenType").doesNotExist())
                .andExpect(jsonPath("$.expiresIn").doesNotExist());
    }

    @Test
    void shouldRejectInvalidEmail()
            throws Exception {

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRequest(
                                "invalid-email", PASSWORD
                        )))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.email").exists());
    }

    @Test
    void shouldRejectEmptyEmail()
            throws Exception {

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRequest("", PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.email").exists());
    }

    @Test
    void shouldRejectEmptyPassword()
            throws Exception {

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRequest(EMAIL, "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.password").exists());
    }

    @Test
    void shouldRejectMissingRequiredFields()
            throws Exception {

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.email").exists())
                .andExpect(jsonPath("$.password").exists());
    }

    @Test
    void shouldRejectMalformedJson()
            throws Exception {

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "\u00E9"})
    void shouldRejectPasswordExceeding72Bytes(
            String character) throws Exception {

        String password = character.equals("a")
                ? character.repeat(73)
                : character.repeat(37);

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRequest(EMAIL, password)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.passwordLengthValid").exists());
    }

    @Test
    void shouldLoginUsingUppercaseEmail()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRequest(
                                "RAHUL@EXAMPLE.COM", PASSWORD
                        )))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(EMAIL));
    }

    @Test
    void shouldNotModifyUserDuringLogin()
            throws Exception {

        User before = createUser(UserRole.CUSTOMER, true);

        Long originalId = before.getId();

        // Reload to capture database timestamp precision.
        before = userRepository.findById(originalId)
                .orElseThrow();

        long originalCount = userRepository.count();

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRequest(EMAIL, PASSWORD)))
                .andExpect(status().isOk());

        User after = userRepository
                .findById(originalId)
                .orElseThrow();

        assertEquals(originalCount, userRepository.count());
        assertEquals(before.getId(), after.getId());
        assertEquals(before.getFullName(), after.getFullName());
        assertEquals(before.getEmail(), after.getEmail());
        assertEquals(before.getPassword(), after.getPassword());
        assertEquals(before.getPhoneNumber(), after.getPhoneNumber());
        assertEquals(before.getRole(), after.getRole());
        assertEquals(before.isEnabled(), after.isEnabled());
        assertEquals(before.getCreatedAt(), after.getCreatedAt());
        assertEquals(before.getUpdatedAt(), after.getUpdatedAt());
    }

    @Test
    void shouldRejectEmailExceeding150Characters()
            throws Exception {

        String email = "a".repeat(145) + "@example.com";

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRequest(email, PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.email").exists());
    }

    @Test
    void shouldAcceptPasswordWithExactly72Bytes()
            throws Exception {

        String password = "SecurePass@123" + "a".repeat(58);

        User user = createUser(UserRole.CUSTOMER, true);

        user.setPassword(passwordEncoder.encode(password));

        userRepository.save(user);

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRequest(EMAIL, password)))
                .andExpect(status().isOk());
    }
}
