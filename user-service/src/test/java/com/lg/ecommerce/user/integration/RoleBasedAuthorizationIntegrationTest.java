
package com.lg.ecommerce.user.integration;

import com.lg.ecommerce.user.controller.CustomerController;
import com.lg.ecommerce.user.controller.SellerController;
import com.lg.ecommerce.user.controller.AdminController;
import com.lg.ecommerce.user.entity.User;
import com.lg.ecommerce.user.entity.UserRole;
import com.lg.ecommerce.user.repository.UserRepository;
import com.lg.ecommerce.user.security.CustomUserDetailsService;
import com.lg.ecommerce.user.security.JwtService;

import com.jayway.jsonpath.JsonPath;

import io.jsonwebtoken.Jwts;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;

import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

import static org.springframework.test.web.servlet.request
        .MockMvcRequestBuilders.get;

import static org.springframework.test.web.servlet.request
        .MockMvcRequestBuilders.post;

import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.*;

@SpringBootTest(properties = {

        "spring.datasource.url=jdbc:h2:mem:lg_ecommerce_rbac_test;MODE=MySQL;DB_CLOSE_DELAY=-1",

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
class RoleBasedAuthorizationIntegrationTest {

    private static final String EMAIL =
            "rbac@example.com";

    private static final String PASSWORD =
            "SecurePass@123";

    private static final String CUSTOMER_URL =
            "/api/customers/dashboard";

    private static final String SELLER_URL =
            "/api/sellers/dashboard";

    private static final String ADMIN_URL =
            "/api/admin/dashboard";

    private static final String LOGIN_URL =
            "/api/users/login";

    private static final String REGISTER_URL =
            "/api/users/register";

    private static final String TOKEN_ERROR =
            "Invalid or expired access token";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private CustomUserDetailsService userDetailsService;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private CustomerController customerController;

    @Autowired
    private SellerController sellerController;

    @Autowired
    private AdminController adminController;

    @Value("${jwt.secret}")
    private String jwtSecret;

    @Value("${jwt.issuer}")
    private String jwtIssuer;

    @BeforeEach
    void setUp() throws SQLException {

        // Prevent accidental deletion from the real MySQL database.

        try (Connection connection =
                     dataSource.getConnection()) {

            String actualUrl =
                    connection.getMetaData().getURL();

            String expectedUrl =
                    "jdbc:h2:mem:lg_ecommerce_rbac_test";

            assertTrue(
                    actualUrl.equals(expectedUrl)
                            || actualUrl.startsWith(
                            expectedUrl + ";"
                    ),
                    "Unsafe test database configuration"
            );
        }

        userRepository.deleteAll();
    }

    private User createUser(UserRole role) {

        User user = new User();

        user.setFullName("RBAC Test User");
        user.setEmail(EMAIL);

        user.setPassword(
                passwordEncoder.encode(PASSWORD)
        );

        user.setPhoneNumber("9876543210");
        user.setRole(role);
        user.setEnabled(true);

        return userRepository.save(user);
    }

    private String loginAndGetToken() throws Exception {

        String request = """
                {
                    "email": "%s",
                    "password": "%s"
                }
                """.formatted(EMAIL, PASSWORD);

        MvcResult result = mockMvc.perform(
                        post(LOGIN_URL)
                                .contentType(
                                        MediaType.APPLICATION_JSON
                                )
                                .content(request)
                )
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.accessToken").isNotEmpty()
                )
                .andExpect(
                        jsonPath("$.tokenType").value("Bearer")
                )
                .andReturn();

        return JsonPath.read(
                result.getResponse().getContentAsString(),
                "$.accessToken"
        );
    }

    private void expectForbidden(
            String endpoint,
            String token) throws Exception {

        mockMvc.perform(
                        get(endpoint)
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token
                                )
                )
                .andExpect(status().isForbidden())
                .andExpect(
                        content().contentTypeCompatibleWith(
                                MediaType.APPLICATION_JSON
                        )
                )
                .andExpect(
                        jsonPath("$.message")
                                .value("Access denied")
                );
    }

    private void expectUnauthorized(
            String endpoint,
            String token) throws Exception {

        mockMvc.perform(
                        get(endpoint)
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token
                                )
                )
                .andExpect(status().isUnauthorized())
                .andExpect(
                        content().contentTypeCompatibleWith(
                                MediaType.APPLICATION_JSON
                        )
                )
                .andExpect(
                        jsonPath("$.message").value(TOKEN_ERROR)
                );
    }

    // Tests 1–9: Complete role permission matrix.

    @ParameterizedTest
    @CsvSource({
            "CUSTOMER, /api/customers/dashboard, 200",
            "CUSTOMER, /api/sellers/dashboard, 403",
            "CUSTOMER, /api/admin/dashboard, 403",

            "SELLER, /api/customers/dashboard, 403",
            "SELLER, /api/sellers/dashboard, 200",
            "SELLER, /api/admin/dashboard, 403",

            "ADMIN, /api/customers/dashboard, 403",
            "ADMIN, /api/sellers/dashboard, 403",
            "ADMIN, /api/admin/dashboard, 200"
    })
    void shouldEnforceRolePermissionMatrix(
            UserRole role,
            String endpoint,
            int expectedStatus) throws Exception {

        createUser(role);

        String token = loginAndGetToken();

        if (expectedStatus == 403) {

            expectForbidden(endpoint, token);

        } else {

            String expectedMessage = switch (role) {

                case CUSTOMER ->
                        "Welcome to Customer Dashboard";

                case SELLER ->
                        "Welcome to Seller Dashboard";

                case ADMIN ->
                        "Welcome to Admin Dashboard";
            };

            mockMvc.perform(
                            get(endpoint)
                                    .header(
                                            HttpHeaders.AUTHORIZATION,
                                            "Bearer " + token
                                    )
                    )
                    .andExpect(status().isOk())
                    .andExpect(
                            jsonPath("$.message")
                                    .value(expectedMessage)
                    );
        }
    }

    // Tests 10–12: Common protected endpoint.

    @ParameterizedTest
    @EnumSource(UserRole.class)
    void shouldAllowAllRolesToAccessCommonEndpoint(
            UserRole role) throws Exception {

        createUser(role);

        String token = loginAndGetToken();

        mockMvc.perform(
                        get("/api/users/test")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token
                                )
                )
                .andExpect(status().isOk());
    }

    // Tests 13–15: Missing JWT.

    @ParameterizedTest
    @ValueSource(strings = {
            CUSTOMER_URL,
            SELLER_URL,
            ADMIN_URL
    })
    void shouldRejectMissingJwt(
            String endpoint) throws Exception {

        mockMvc.perform(get(endpoint))
                .andExpect(status().isUnauthorized())
                .andExpect(
                        content().contentTypeCompatibleWith(
                                MediaType.APPLICATION_JSON
                        )
                )
                .andExpect(
                        jsonPath("$.message").value(TOKEN_ERROR)
                );
    }

    // Test 16: Expired JWT.

    @Test
    void shouldRejectExpiredJwt() throws Exception {

        createUser(UserRole.CUSTOMER);

        SecretKey key = new SecretKeySpec(
                Base64.getDecoder().decode(jwtSecret),
                "HmacSHA256"
        );

        Instant now = Instant.now();

        String expiredToken = Jwts.builder()
                .subject(EMAIL)
                .claim("role", "CUSTOMER")
                .issuer(jwtIssuer)
                .issuedAt(Date.from(now.minusSeconds(120)))
                .expiration(Date.from(now.minusSeconds(60)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        expectUnauthorized(CUSTOMER_URL, expiredToken);
    }

    // Test 17: Tampered role claim.

    @Test
    void shouldRejectTamperedRoleClaim() throws Exception {

        createUser(UserRole.CUSTOMER);

        String token = loginAndGetToken();

        String[] parts = token.split("\\.");

        String payload = new String(
                Base64.getUrlDecoder().decode(parts[1]),
                StandardCharsets.UTF_8
        );

        String modifiedPayload = payload.replace(
                "\"CUSTOMER\"",
                "\"ADMIN\""
        );

        assertNotEquals(payload, modifiedPayload);

        String encodedPayload = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(
                        modifiedPayload.getBytes(
                                StandardCharsets.UTF_8
                        )
                );

        String tamperedToken =
                parts[0] + "." +
                        encodedPayload + "." +
                        parts[2];

        expectUnauthorized(ADMIN_URL, tamperedToken);
    }

    // Test 18: Disabled account.

    @Test
    void shouldRejectDisabledAccount() throws Exception {

        User user = createUser(UserRole.CUSTOMER);

        String token = loginAndGetToken();

        user.setEnabled(false);

        userRepository.saveAndFlush(user);

        expectUnauthorized(CUSTOMER_URL, token);
    }

    // Test 19: Deleted account.

    @Test
    void shouldRejectDeletedAccount() throws Exception {

        User user = createUser(UserRole.CUSTOMER);

        String token = loginAndGetToken();

        userRepository.delete(user);
        userRepository.flush();

        expectUnauthorized(CUSTOMER_URL, token);
    }

    // Test 20: Current database role must be used.

    @Test
    void shouldUseCurrentDatabaseRole()
            throws Exception {

        User user = createUser(UserRole.CUSTOMER);

        String token = loginAndGetToken();

        assertEquals(
                "CUSTOMER",
                jwtService.validateToken(token)
                        .get("role", String.class)
        );

        user.setRole(UserRole.SELLER);

        userRepository.saveAndFlush(user);

        expectForbidden(CUSTOMER_URL, token);

        mockMvc.perform(
                        get(SELLER_URL)
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token
                                )
                )
                .andExpect(status().isOk());

        expectForbidden(ADMIN_URL, token);
    }

    // Test 21: Signed role claim cannot override database role.

    @Test
    void shouldNotTrustJwtRoleOverDatabaseRole()
            throws Exception {

        createUser(UserRole.CUSTOMER);

        String token = jwtService.generateToken(
                EMAIL,
                "ADMIN"
        );

        expectForbidden(ADMIN_URL, token);

        mockMvc.perform(
                        get(CUSTOMER_URL)
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token
                                )
                )
                .andExpect(status().isOk());
    }

    // Tests 22–24: Authority mapping.

    @ParameterizedTest
    @EnumSource(UserRole.class)
    void shouldMapRoleToCorrectAuthority(UserRole role) {

        createUser(role);

        List<String> authorities =
                userDetailsService
                        .loadUserByUsername(EMAIL)
                        .getAuthorities()
                        .stream()
                        .map(GrantedAuthority::getAuthority)
                        .toList();

        assertEquals(
                List.of("ROLE_" + role.name()),
                authorities
        );
    }

    // Tests 25–27: Public registration.

    @ParameterizedTest
    @CsvSource({
            "CUSTOMER, 201",
            "SELLER, 201",
            "ADMIN, 400"
    })
    void shouldPreservePublicRegistration(
            String role,
            int expectedStatus) throws Exception {

        String request = """
                {
                    "fullName": "RBAC Test User",
                    "email": "%s",
                    "password": "%s",
                    "phoneNumber": "9876543210",
                    "role": "%s"
                }
                """.formatted(EMAIL, PASSWORD, role);

        mockMvc.perform(
                        post(REGISTER_URL)
                                .contentType(
                                        MediaType.APPLICATION_JSON
                                )
                                .content(request)
                )
                .andExpect(status().is(expectedStatus));

        if (expectedStatus == 201) {

            User savedUser = userRepository
                    .findByEmail(EMAIL)
                    .orElseThrow();

            assertEquals(
                    UserRole.valueOf(role),
                    savedUser.getRole()
            );

        } else {

            assertFalse(
                    userRepository.existsByEmail(EMAIL)
            );
        }
    }

    // Tests 28–30: Public health endpoints.

    @ParameterizedTest
    @ValueSource(strings = {
            "/actuator/health",
            "/actuator/health/liveness",
            "/actuator/health/readiness"
    })
    void shouldKeepHealthEndpointsPublic(
            String endpoint) throws Exception {

        mockMvc.perform(get(endpoint))
                .andExpect(status().isOk());
    }

    // Test 31: Stateless authentication.

    @Test
    void shouldNotCreateAuthenticatedSession()
            throws Exception {

        createUser(UserRole.CUSTOMER);

        String token = loginAndGetToken();

        MvcResult result = mockMvc.perform(
                        get(CUSTOMER_URL)
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token
                                )
                )
                .andExpect(status().isOk())
                .andReturn();

        assertNull(
                result.getRequest().getSession(false)
        );

        mockMvc.perform(get(CUSTOMER_URL))
                .andExpect(status().isUnauthorized());
    }

    // Test 32: Request headers cannot escalate privileges.

    @Test
    void shouldIgnoreUntrustedRoleHeader()
            throws Exception {

        createUser(UserRole.CUSTOMER);

        String token = loginAndGetToken();

        mockMvc.perform(
                        get(ADMIN_URL)
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token
                                )
                                .header("X-User-Role", "ADMIN")
                )
                .andExpect(status().isForbidden())
                .andExpect(
                        jsonPath("$.message")
                                .value("Access denied")
                );
    }

    // Tests 33–35: Method-level security.
    // Direct bean invocation bypasses URL security.

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void shouldEnforceCustomerMethodSecurity() {

        assertEquals(
                "Welcome to Customer Dashboard",
                customerController.getDashboard()
                        .get("message")
        );

        assertThrows(
                AccessDeniedException.class,
                sellerController::getDashboard
        );

        assertThrows(
                AccessDeniedException.class,
                adminController::getDashboard
        );
    }

    @Test
    @WithMockUser(roles = "SELLER")
    void shouldEnforceSellerMethodSecurity() {

        assertEquals(
                "Welcome to Seller Dashboard",
                sellerController.getDashboard()
                        .get("message")
        );

        assertThrows(
                AccessDeniedException.class,
                customerController::getDashboard
        );

        assertThrows(
                AccessDeniedException.class,
                adminController::getDashboard
        );
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void shouldEnforceAdminMethodSecurity() {

        assertEquals(
                "Welcome to Admin Dashboard",
                adminController.getDashboard()
                        .get("message")
        );

        assertThrows(
                AccessDeniedException.class,
                customerController::getDashboard
        );

        assertThrows(
                AccessDeniedException.class,
                sellerController::getDashboard
        );
    }
}
