package com.lg.ecommerce.user.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private static final String SECRET =
            "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";

    private static final String ISSUER =
            "lg-ecommerce-user-service";

    private static final String EMAIL =
            "rahul@example.com";

    private JwtService jwtService;

    @BeforeEach
    void setUp() {

        jwtService = new JwtService(
                SECRET,
                900000,
                ISSUER
        );
    }

    private SecretKey signingKey() {

        return new SecretKeySpec(
                Base64.getDecoder().decode(SECRET),
                "HmacSHA256"
        );
    }

    @Test
    void shouldGenerateValidToken() {

        String token = jwtService.generateToken(
                EMAIL,
                "CUSTOMER"
        );

        assertNotNull(token);
        assertEquals(3, token.split("\\.").length);

        assertDoesNotThrow(() ->
                jwtService.validateToken(token)
        );
    }

    @Test
    void shouldContainRequiredClaims() {

        String token = jwtService.generateToken(
                EMAIL,
                "CUSTOMER"
        );

        Claims claims = jwtService.validateToken(token);

        assertEquals(EMAIL, claims.getSubject());

        assertEquals(
                "CUSTOMER",
                claims.get("role", String.class)
        );

        assertEquals(ISSUER, claims.getIssuer());

        assertNotNull(claims.getIssuedAt());

        assertNotNull(claims.getExpiration());
    }

    @Test
    void shouldConfigureCorrectExpiration() {

        String token = jwtService.generateToken(
                EMAIL,
                "CUSTOMER"
        );

        Claims claims = jwtService.validateToken(token);

        long validity =
                claims.getExpiration().getTime()
                        - claims.getIssuedAt().getTime();

        assertEquals(900000L, validity);

        assertEquals(
                900L,
                jwtService.getExpirationInSeconds()
        );
    }

    @Test
    void shouldExtractUsername() {

        String token = jwtService.generateToken(
                EMAIL,
                "CUSTOMER"
        );

        assertEquals(
                EMAIL,
                jwtService.extractUsername(token)
        );
    }

    @Test
    void shouldRejectMalformedToken() {

        assertThrows(
                JwtException.class,
                () -> jwtService.validateToken(
                        "invalid.jwt.token"
                )
        );
    }

    @Test
    void shouldRejectExpiredToken() {

        Instant now = Instant.now();

        String expiredToken = Jwts.builder()
                .subject(EMAIL)
                .claim("role", "CUSTOMER")
                .issuer(ISSUER)
                .issuedAt(
                        Date.from(now.minusSeconds(120))
                )
                .expiration(
                        Date.from(now.minusSeconds(60))
                )
                .signWith(signingKey(), Jwts.SIG.HS256)
                .compact();

        assertThrows(
                ExpiredJwtException.class,
                () -> jwtService.validateToken(
                        expiredToken
                )
        );
    }

    @Test
    void shouldRejectTamperedToken() {

        String token = jwtService.generateToken(
                EMAIL,
                "CUSTOMER"
        );

        String[] parts = token.split("\\.");

        String signature = parts[2];

        char replacement =
                signature.charAt(0) == 'A' ? 'B' : 'A';

        String tamperedToken =
                parts[0] + "." + parts[1] + "."
                        + replacement + signature.substring(1);

        assertThrows(
                JwtException.class,
                () -> jwtService.validateToken(
                        tamperedToken
                )
        );
    }

    @Test
    void shouldRejectTokenSignedWithDifferentKey() {

        SecretKey differentKey =
                Jwts.SIG.HS256.key().build();

        Instant now = Instant.now();

        String token = Jwts.builder()
                .subject(EMAIL)
                .claim("role", "CUSTOMER")
                .issuer(ISSUER)
                .issuedAt(Date.from(now))
                .expiration(
                        Date.from(now.plusSeconds(900))
                )
                .signWith(differentKey, Jwts.SIG.HS256)
                .compact();

        assertThrows(
                JwtException.class,
                () -> jwtService.validateToken(token)
        );
    }

    @Test
    void shouldRejectIncorrectIssuer() {

        Instant now = Instant.now();

        String token = Jwts.builder()
                .subject(EMAIL)
                .claim("role", "CUSTOMER")
                .issuer("untrusted-service")
                .issuedAt(Date.from(now))
                .expiration(
                        Date.from(now.plusSeconds(900))
                )
                .signWith(signingKey(), Jwts.SIG.HS256)
                .compact();

        assertThrows(
                JwtException.class,
                () -> jwtService.validateToken(token)
        );
    }

    @Test
    void shouldRejectUnsupportedSigningAlgorithm() {

        SecretKey key = Jwts.SIG.HS384.key().build();

        String encodedKey = Base64.getEncoder()
                .encodeToString(key.getEncoded());

        JwtService service = new JwtService(
                encodedKey,
                900000,
                ISSUER
        );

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

        assertThrows(
                JwtException.class,
                () -> service.validateToken(token)
        );
    }

    @Test
    void shouldRejectMissingSecret() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new JwtService(
                        "",
                        900000,
                        ISSUER
                )
        );
    }

    @Test
    void shouldRejectInvalidBase64Secret() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new JwtService(
                        "invalid@secret!",
                        900000,
                        ISSUER
                )
        );
    }

    @Test
    void shouldRejectWeakSigningKey() {

        String weakKey = Base64.getEncoder()
                .encodeToString(new byte[16]);

        assertThrows(
                IllegalArgumentException.class,
                () -> new JwtService(
                        weakKey,
                        900000,
                        ISSUER
                )
        );
    }

    @Test
    void shouldRejectInvalidExpirationConfiguration() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new JwtService(
                        SECRET,
                        0,
                        ISSUER
                )
        );
    }

    @Test
    void shouldRejectMissingIssuerConfiguration() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new JwtService(
                        SECRET,
                        900000,
                        ""
                )
        );
    }

    @Test
    void shouldRejectTokenWithoutExpiration() {

        String token = Jwts.builder()
                .subject(EMAIL)
                .claim("role", "CUSTOMER")
                .issuer(ISSUER)
                .issuedAt(new Date())
                .signWith(signingKey(), Jwts.SIG.HS256)
                .compact();

        assertThrows(
                JwtException.class,
                () -> jwtService.validateToken(token)
        );
    }

    @Test
    void shouldRejectTokenWithoutSubject() {

        String token = Jwts.builder()
                .claim("role", "CUSTOMER")
                .issuer(ISSUER)
                .issuedAt(new Date())
                .expiration(
                        Date.from(
                                Instant.now().plusSeconds(900)
                        )
                )
                .signWith(signingKey(), Jwts.SIG.HS256)
                .compact();

        assertThrows(
                JwtException.class,
                () -> jwtService.validateToken(token)
        );
    }

    @Test
    void shouldRejectTokenWithoutRole() {

        String token = Jwts.builder()
                .subject(EMAIL)
                .issuer(ISSUER)
                .issuedAt(new Date())
                .expiration(
                        Date.from(
                                Instant.now().plusSeconds(900)
                        )
                )
                .signWith(signingKey(), Jwts.SIG.HS256)
                .compact();

        assertThrows(
                JwtException.class,
                () -> jwtService.validateToken(token)
        );
    }

    @Test
    void shouldRejectTokenWithoutIssuedAt() {

        String token = Jwts.builder()
                .subject(EMAIL)
                .claim("role", "CUSTOMER")
                .issuer(ISSUER)
                .expiration(
                        Date.from(
                                Instant.now().plusSeconds(900)
                        )
                )
                .signWith(signingKey(), Jwts.SIG.HS256)
                .compact();

        assertThrows(
                JwtException.class,
                () -> jwtService.validateToken(token)
        );
    }
}