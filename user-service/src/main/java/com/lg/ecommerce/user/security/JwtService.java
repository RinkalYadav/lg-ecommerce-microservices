package com.lg.ecommerce.user.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import java.time.Instant;
import java.util.Base64;
import java.util.Date;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final long expiration;
    private final String issuer;
    private final JwtParser jwtParser;

    public JwtService(
            @Value("${jwt.secret}") String secret,
            @Value("${jwt.expiration}") long expiration,
            @Value("${jwt.issuer}") String issuer) {

        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException(
                    "JWT signing secret must be configured"
            );
        }

        byte[] keyBytes;

        try {
            keyBytes = Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(
                    "JWT signing secret must be valid Base64"
            );
        }

        if (keyBytes.length < 32) {
            throw new IllegalArgumentException(
                    "JWT signing key must contain at least 256 bits"
            );
        }

        if (expiration <= 0) {
            throw new IllegalArgumentException(
                    "JWT expiration must be positive"
            );
        }

        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException(
                    "JWT issuer must be configured"
            );
        }

        this.signingKey = new SecretKeySpec(
                keyBytes,
                "HmacSHA256"
        );

        this.expiration = expiration;
        this.issuer = issuer;

        this.jwtParser = Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(issuer)
                .build();
    }

    public String generateToken(
            String email,
            String role) {

        Instant issuedAt = Instant.now();

        Instant expiresAt = issuedAt.plusMillis(
                expiration
        );

        return Jwts.builder()
                .subject(email)
                .claim("role", role)
                .issuer(issuer)
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    public Claims validateToken(String token) {

        Jws<Claims> signedClaims =
                jwtParser.parseSignedClaims(token);

        if (!Jwts.SIG.HS256.getId()
                .equals(signedClaims.getHeader().getAlgorithm())) {

            throw new JwtException(
                    "Unsupported JWT signature algorithm"
            );
        }

        Claims claims = signedClaims.getPayload();

        if (claims.getSubject() == null
                || claims.getSubject().isBlank()) {

            throw new JwtException(
                    "JWT subject is missing"
            );
        }

        if (claims.getExpiration() == null
                || claims.getIssuedAt() == null) {

            throw new JwtException(
                    "Required JWT timestamps are missing"
            );
        }

        String role = claims.get("role", String.class);

        if (role == null || role.isBlank()) {

            throw new JwtException(
                    "JWT role is missing"
            );
        }

        return claims;
    }

    public String extractUsername(String token) {

        return validateToken(token).getSubject();
    }

    public long getExpirationInSeconds() {

        return expiration / 1000;
    }
}