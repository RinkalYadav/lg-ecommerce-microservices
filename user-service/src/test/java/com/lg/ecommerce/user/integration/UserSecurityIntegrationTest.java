package com.lg.ecommerce.user.integration;

import com.lg.ecommerce.user.entity.User;
import com.lg.ecommerce.user.entity.UserRole;
import com.lg.ecommerce.user.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {

        "spring.datasource.url=jdbc:h2:mem:lg_ecommerce_security_test;MODE=MySQL;DB_CLOSE_DELAY=-1",

        "spring.datasource.driver-class-name=org.h2.Driver",

        "spring.datasource.username=sa",

        "spring.datasource.password=",

        "spring.jpa.hibernate.ddl-auto=create-drop",

        "spring.cloud.config.enabled=false",

        "spring.cloud.discovery.enabled=false",

        "eureka.client.enabled=false",

        "management.endpoint.health.probes.enabled=true",

        "management.endpoints.web.exposure.include=health,info",

        "management.endpoint.info.access=read-only"

})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserSecurityIntegrationTest {

    private static final String TEST_URL =
            "/api/users/test";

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

            String url = connection.getMetaData().getURL();

            String expectedUrl =
                    "jdbc:h2:mem:lg_ecommerce_security_test";

            assertTrue(
                    url.equals(expectedUrl)
                            || url.startsWith(expectedUrl + ";"),
                    "Unsafe test database configuration"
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

        user.setPassword(
                passwordEncoder.encode(PASSWORD)
        );

        user.setPhoneNumber("9876543210");
        user.setRole(role);
        user.setEnabled(enabled);

        return userRepository.save(user);
    }

    @Test
    void shouldRejectRequestWithoutAuthentication()
            throws Exception {

        mockMvc.perform(get(TEST_URL))

                .andExpect(status().isUnauthorized())

                .andExpect(content().contentTypeCompatibleWith(
                        MediaType.APPLICATION_JSON
                ))

                .andExpect(jsonPath("$.message")
                        .value("Invalid email or password"));
    }

    @Test
    void shouldAllowAuthenticatedCustomer()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        mockMvc.perform(
                        get(TEST_URL)
                                .with(httpBasic(EMAIL, PASSWORD))
                )

                .andExpect(status().isOk())

                .andExpect(jsonPath("$.message")
                        .value("User Service is running successfully"))

                .andExpect(jsonPath("$.password").doesNotExist())

                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void shouldAllowAuthenticatedSeller()
            throws Exception {

        createUser(UserRole.SELLER, true);

        mockMvc.perform(
                        get(TEST_URL)
                                .with(httpBasic(EMAIL, PASSWORD))
                )

                .andExpect(status().isOk());
    }

    @Test
    void shouldRejectWrongPassword()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        mockMvc.perform(
                        get(TEST_URL)
                                .with(httpBasic(
                                        EMAIL,
                                        "WrongPassword@123"
                                ))
                )

                .andExpect(status().isUnauthorized())

                .andExpect(jsonPath("$.message")
                        .value("Invalid email or password"));
    }

    @Test
    void shouldRejectUnregisteredUser()
            throws Exception {

        mockMvc.perform(
                        get(TEST_URL)
                                .with(httpBasic(
                                        "unknown@example.com",
                                        PASSWORD
                                ))
                )

                .andExpect(status().isUnauthorized())

                .andExpect(jsonPath("$.message")
                        .value("Invalid email or password"));
    }

    @Test
    void shouldRejectDisabledAccount()
            throws Exception {

        createUser(UserRole.CUSTOMER, false);

        mockMvc.perform(
                        get(TEST_URL)
                                .with(httpBasic(EMAIL, PASSWORD))
                )

                .andExpect(status().isUnauthorized())

                .andExpect(jsonPath("$.message")
                        .value("Invalid email or password"));
    }

    @Test
    void shouldNormalizeEmailDuringAuthentication()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        mockMvc.perform(
                        get(TEST_URL)
                                .with(httpBasic(
                                        "RAHUL@EXAMPLE.COM",
                                        PASSWORD
                                ))
                )

                .andExpect(status().isOk());
    }

    @Test
    void shouldAllowPublicHealthEndpoint()
            throws Exception {

        mockMvc.perform(get("/actuator/health"))

                .andExpect(status().isOk());
    }

    @Test
    void shouldAllowPublicLivenessEndpoint()
            throws Exception {

        mockMvc.perform(get("/actuator/health/liveness"))

                .andExpect(status().isOk());
    }

    @Test
    void shouldAllowPublicReadinessEndpoint()
            throws Exception {

        mockMvc.perform(get("/actuator/health/readiness"))

                .andExpect(status().isOk());
    }

    @Test
    void shouldNotCreateAuthenticatedHttpSession()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        mockMvc.perform(
                        get(TEST_URL)
                                .with(httpBasic(EMAIL, PASSWORD))
                )

                .andExpect(status().isOk())

                .andExpect(result ->
                        assertNull(
                                result.getRequest().getSession(false)
                        )
                );

        mockMvc.perform(get(TEST_URL))

                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldNotReturnDefaultHtmlLoginPage()
            throws Exception {

        mockMvc.perform(get("/login")
                        .accept(MediaType.TEXT_HTML))

                .andExpect(status().isUnauthorized())

                .andExpect(content().contentTypeCompatibleWith(
                        MediaType.APPLICATION_JSON
                ))

                .andExpect(jsonPath("$.message")
                        .value("Invalid email or password"));
    }

    @Test
    void shouldProtectOtherEndpointsByDefault()
            throws Exception {

        mockMvc.perform(get("/actuator/info"))

                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldRejectOversizedBasicAuthPassword()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        String oversizedPassword = "a".repeat(80);

        mockMvc.perform(
                        get(TEST_URL)
                                .with(httpBasic(
                                        EMAIL,
                                        oversizedPassword
                                ))
                )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message")
                        .value("Invalid email or password"));
    }

    @Test
    void shouldAllowAuthenticatedAccessToInfoEndpoint()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        mockMvc.perform(
                        get("/actuator/info")
                                .with(httpBasic(EMAIL, PASSWORD))
                )
                .andExpect(status().isOk());
    }
}