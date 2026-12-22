package com.lg.ecommerce.user.integration;

import com.lg.ecommerce.user.entity.User;
import com.lg.ecommerce.user.entity.UserRole;
import com.lg.ecommerce.user.repository.UserRepository;
import com.lg.ecommerce.user.security.JwtService;

import com.jayway.jsonpath.JsonPath;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;

import java.sql.Connection;
import java.sql.SQLException;

import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

import static org.springframework.security.test.web.servlet.request
        .SecurityMockMvcRequestPostProcessors.httpBasic;

import static org.springframework.test.web.servlet.request
        .MockMvcRequestBuilders.get;

import static org.springframework.test.web.servlet.request
        .MockMvcRequestBuilders.post;

import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.*;

@SpringBootTest(properties = {

        "spring.datasource.url=jdbc:h2:mem:lg_ecommerce_jwt_test;MODE=MySQL;DB_CLOSE_DELAY=-1",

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
class JwtAuthenticationIntegrationTest {

    private static final String LOGIN_URL =
            "/api/users/login";

    private static final String TEST_URL =
            "/api/users/test";

    private static final String EMAIL =
            "rahul@example.com";

    private static final String PASSWORD =
            "SecurePass@123";

    private static final String ISSUER =
            "lg-ecommerce-user-service";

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
    private DataSource dataSource;

    @Value("${jwt.secret}")
    private String jwtSecret;

    @BeforeEach
    void setUp() throws SQLException {

        try (Connection connection =
                     dataSource.getConnection()) {

            String databaseUrl =
                    connection.getMetaData().getURL();

            String expectedUrl =
                    "jdbc:h2:mem:lg_ecommerce_jwt_test";

            assertTrue(
                    databaseUrl.equals(expectedUrl)
                            || databaseUrl.startsWith(
                            expectedUrl + ";"
                    ),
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

    private String loginAndGetToken(
            String email,
            String password)
            throws Exception {

        String request = """
                {
                    "email": "%s",
                    "password": "%s"
                }
                """.formatted(email, password);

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
                .andExpect(
                        jsonPath("$.expiresIn").value(900)
                )
                .andReturn();

        return JsonPath.read(
                result.getResponse().getContentAsString(),
                "$.accessToken"
        );
    }

    private SecretKey signingKey() {

        return new SecretKeySpec(
                Base64.getDecoder().decode(jwtSecret),
                "HmacSHA256"
        );
    }

    private String createSignedToken(
            SecretKey key,
            String issuer,
            Instant issuedAt,
            Instant expiresAt) {

        return Jwts.builder()
                .subject(EMAIL)
                .claim("role", "CUSTOMER")
                .issuer(issuer)
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    private void expectUnauthorizedToken(
            String token)
            throws Exception {

        mockMvc.perform(
                        get(TEST_URL)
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

    @Test
    void shouldAllowCustomerLoginAndProtectedAccess()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        String token = loginAndGetToken(
                EMAIL,
                PASSWORD
        );

        Claims claims = jwtService.validateToken(token);

        assertEquals(EMAIL, claims.getSubject());

        assertEquals(
                "CUSTOMER",
                claims.get("role", String.class)
        );

        mockMvc.perform(
                        get(TEST_URL)
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token
                                )
                )
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.message").value(
                                "User Service is running successfully"
                        )
                )
                .andExpect(
                        jsonPath("$.password").doesNotExist()
                )
                .andExpect(
                        jsonPath("$.passwordHash").doesNotExist()
                );
    }

    @Test
    void shouldAllowSellerLoginAndProtectedAccess()
            throws Exception {

        createUser(UserRole.SELLER, true);

        String token = loginAndGetToken(
                EMAIL,
                PASSWORD
        );

        assertEquals(
                "SELLER",
                jwtService.validateToken(token)
                        .get("role", String.class)
        );

        mockMvc.perform(
                        get(TEST_URL)
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token
                                )
                )
                .andExpect(status().isOk());
    }

    @Test
    void shouldRejectRequestWithoutToken()
            throws Exception {

        mockMvc.perform(get(TEST_URL))
                .andExpect(status().isUnauthorized())
                .andExpect(
                        header().string(
                                HttpHeaders.WWW_AUTHENTICATE,
                                "Bearer"
                        )
                )
                .andExpect(
                        jsonPath("$.message").value(TOKEN_ERROR)
                );
    }

    @Test
    void shouldRejectMalformedToken()
            throws Exception {

        expectUnauthorizedToken("invalid.jwt.token");
    }

    @Test
    void shouldRejectExpiredToken()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        Instant now = Instant.now();

        String token = createSignedToken(
                signingKey(),
                ISSUER,
                now.minusSeconds(120),
                now.minusSeconds(60)
        );

        expectUnauthorizedToken(token);
    }

    @Test
    void shouldRejectTamperedToken()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        String token = loginAndGetToken(
                EMAIL,
                PASSWORD
        );

        String[] parts = token.split("\\.");

        String signature = parts[2];

        char replacement =
                signature.charAt(0) == 'A' ? 'B' : 'A';

        String tamperedToken =
                parts[0] + "." + parts[1] + "."
                        + replacement + signature.substring(1);

        expectUnauthorizedToken(tamperedToken);
    }

    @Test
    void shouldRejectTokenSignedWithDifferentKey()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        SecretKey differentKey =
                Jwts.SIG.HS256.key().build();

        Instant now = Instant.now();

        String token = createSignedToken(
                differentKey,
                ISSUER,
                now,
                now.plusSeconds(900)
        );

        expectUnauthorizedToken(token);
    }

    @Test
    void shouldRejectIncorrectIssuer()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        Instant now = Instant.now();

        String token = createSignedToken(
                signingKey(),
                "untrusted-service",
                now,
                now.plusSeconds(900)
        );

        expectUnauthorizedToken(token);
    }

    @Test
    void shouldRejectUnsupportedSigningAlgorithm()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        SecretKey key = Jwts.SIG.HS384.key().build();

        Instant now = Instant.now();

        String token = Jwts.builder()
                .subject(EMAIL)
                .claim("role", "CUSTOMER")
                .issuer(ISSUER)
                .issuedAt(Date.from(now))
                .expiration(
                        Date.from(now.plusSeconds(900))
                )
                .signWith(key, Jwts.SIG.HS384)
                .compact();

        expectUnauthorizedToken(token);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Bearer",
            "Bearer ",
            "Bearer  invalid",
            "Bearer invalid token",
            "Token invalid"
    })
    void shouldRejectInvalidAuthorizationHeader(
            String authorizationHeader)
            throws Exception {

        mockMvc.perform(
                        get(TEST_URL)
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        authorizationHeader
                                )
                )
                .andExpect(status().isUnauthorized())
                .andExpect(
                        jsonPath("$.message").value(TOKEN_ERROR)
                );
    }

    @Test
    void shouldRejectDisabledAccountWithExistingToken()
            throws Exception {

        User user = createUser(
                UserRole.CUSTOMER,
                true
        );

        String token = loginAndGetToken(
                EMAIL,
                PASSWORD
        );

        user.setEnabled(false);

        userRepository.saveAndFlush(user);

        expectUnauthorizedToken(token);
    }

    @Test
    void shouldRejectDeletedAccountWithExistingToken()
            throws Exception {

        User user = createUser(
                UserRole.CUSTOMER,
                true
        );

        String token = loginAndGetToken(
                EMAIL,
                PASSWORD
        );

        userRepository.deleteById(user.getId());

        expectUnauthorizedToken(token);
    }

    @Test
    void shouldRejectHttpBasicAuthentication()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        mockMvc.perform(
                        get(TEST_URL)
                                .with(
                                        httpBasic(
                                                EMAIL,
                                                PASSWORD
                                        )
                                )
                )
                .andExpect(status().isUnauthorized())
                .andExpect(
                        jsonPath("$.message").value(TOKEN_ERROR)
                );
    }

    @Test
    void shouldRejectOversizedBasicAuthPassword()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        mockMvc.perform(
                        get(TEST_URL)
                                .with(
                                        httpBasic(
                                                EMAIL,
                                                "a".repeat(80)
                                        )
                                )
                )
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldNormalizeEmailBeforeTokenGeneration()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        String token = loginAndGetToken(
                "RAHUL@EXAMPLE.COM",
                PASSWORD
        );

        assertEquals(
                EMAIL,
                jwtService.extractUsername(token)
        );
    }

    @Test
    void shouldNotCreateAuthenticatedHttpSession()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        String token = loginAndGetToken(
                EMAIL,
                PASSWORD
        );

        MvcResult result = mockMvc.perform(
                        get(TEST_URL)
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

        mockMvc.perform(get(TEST_URL))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldClearSecurityContextAfterRequest()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        String token = loginAndGetToken(
                EMAIL,
                PASSWORD
        );

        mockMvc.perform(
                        get(TEST_URL)
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token
                                )
                )
                .andExpect(status().isOk());

        Authentication authentication =
                SecurityContextHolder.getContext()
                        .getAuthentication();

        assertNull(authentication);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/actuator/health",
            "/actuator/health/liveness",
            "/actuator/health/readiness"
    })
    void shouldAllowPublicHealthEndpoints(
            String endpoint)
            throws Exception {

        mockMvc.perform(get(endpoint))
                .andExpect(status().isOk());
    }

    @Test
    void shouldProtectActuatorInfoEndpoint()
            throws Exception {

        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldAllowAuthenticatedActuatorInfoAccess()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        String token = loginAndGetToken(
                EMAIL,
                PASSWORD
        );

        mockMvc.perform(
                        get("/actuator/info")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token
                                )
                )
                .andExpect(status().isOk());
    }

    @Test
    void shouldNotReturnDefaultHtmlLoginPage()
            throws Exception {

        mockMvc.perform(
                        get("/login")
                                .accept(MediaType.TEXT_HTML)
                )
                .andExpect(status().isUnauthorized())
                .andExpect(
                        content().contentTypeCompatibleWith(
                                MediaType.APPLICATION_JSON
                        )
                );
    }

    @Test
    void shouldAllowPublicRegistration()
            throws Exception {

        String request = """
                {
                    "fullName": "Rahul Sharma",
                    "email": "rahul@example.com",
                    "password": "SecurePass@123",
                    "phoneNumber": "9876543210",
                    "role": "CUSTOMER"
                }
                """;

        mockMvc.perform(
                        post("/api/users/register")
                                .contentType(
                                        MediaType.APPLICATION_JSON
                                )
                                .content(request)
                )
                .andExpect(status().isCreated())
                .andExpect(
                        jsonPath("$.password").doesNotExist()
                )
                .andExpect(
                        jsonPath("$.accessToken").doesNotExist()
                );
    }

    @Test
    void shouldRejectInvalidLoginWithoutGeneratingToken()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        String request = """
                {
                    "email": "rahul@example.com",
                    "password": "WrongPassword@123"
                }
                """;

        mockMvc.perform(
                        post(LOGIN_URL)
                                .contentType(
                                        MediaType.APPLICATION_JSON
                                )
                                .content(request)
                )
                .andExpect(status().isUnauthorized())
                .andExpect(
                        jsonPath("$.message").value(
                                "Invalid email or password"
                        )
                )
                .andExpect(
                        jsonPath("$.accessToken").doesNotExist()
                );
    }

    @Test
    void shouldAllowPublicHealthWithInvalidToken()
            throws Exception {

        mockMvc.perform(
                        get("/actuator/health")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer invalid-token"
                                )
                )
                .andExpect(status().isOk());
    }

    @Test
    void shouldNotExposeSensitiveJwtClaims()
            throws Exception {

        createUser(UserRole.CUSTOMER, true);

        String token = loginAndGetToken(
                EMAIL,
                PASSWORD
        );

        Claims claims = jwtService.validateToken(token);

        assertFalse(claims.containsKey("password"));
        assertFalse(claims.containsKey("passwordHash"));
        assertFalse(claims.containsKey("secret"));
        assertFalse(claims.containsKey("signingKey"));
    }

    @Test
    void currentUserReturnsStableIdAndCurrentRoleWithoutPassword()
            throws Exception {

        User user = createUser(UserRole.SELLER, true);

        String token = loginAndGetToken(EMAIL, PASSWORD);

        user.setRole(UserRole.CUSTOMER);
        userRepository.saveAndFlush(user);

        mockMvc.perform(
                        get("/api/users/me")
                                .header(HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token)
                                .header("X-User-Id", "999")
                                .header("X-User-Role", "ADMIN")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id")
                        .value(user.getId().intValue()))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.password").doesNotExist());

        user.setEnabled(false);
        userRepository.saveAndFlush(user);

        mockMvc.perform(
                        get("/api/users/me")
                                .header(HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token)
                )
                .andExpect(status().isUnauthorized());
    }

    @Test
    void currentUserRejectsAnonymousAndDeletedAccounts()
            throws Exception {

        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized());

        User user = createUser(UserRole.SELLER, true);

        String token = loginAndGetToken(EMAIL, PASSWORD);

        userRepository.delete(user);

        mockMvc.perform(
                        get("/api/users/me")
                                .header(HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token)
                )
                .andExpect(status().isUnauthorized());
    }
}