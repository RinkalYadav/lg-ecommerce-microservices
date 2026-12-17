package com.lg.ecommerce.api_gateway.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;

@Service
public class JwtValidationService {

    private final JwtParser jwtParser;

    public JwtValidationService(
            @Value("${jwt.secret}") String secret,
            @Value("${jwt.issuer}") String issuer) {

        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException(
                    "JWT signing secret must be configured");
        }

        byte[] keyBytes;

        try {
            keyBytes = Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(
                    "JWT signing secret must be valid Base64");
        }

        if (keyBytes.length < 32) {
            throw new IllegalArgumentException(
                    "JWT signing key must contain at least 256 bits");
        }

        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException(
                    "JWT issuer must be configured");
        }

        SecretKey signingKey = new SecretKeySpec(
                keyBytes, "HmacSHA256");

        // Same JJWT parser style as LG-117. Do not use sig().clear().
        this.jwtParser = Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(issuer)
                .build();
    }

    public Claims validateToken(String token) {

        Jws<Claims> signedClaims =
                jwtParser.parseSignedClaims(token);

        if (!Jwts.SIG.HS256.getId()
                .equals(signedClaims.getHeader().getAlgorithm())) {
            throw new JwtException(
                    "Unsupported JWT signature algorithm");
        }

        Claims claims = signedClaims.getPayload();

        if (claims.getSubject() == null
                || claims.getSubject().isBlank()) {
            throw new JwtException("JWT subject is missing");
        }

        if (claims.getExpiration() == null
                || claims.getIssuedAt() == null) {
            throw new JwtException(
                    "Required JWT timestamps are missing");
        }

        String role = claims.get("role", String.class);
        if (role == null || role.isBlank()) {
            throw new JwtException("JWT role is missing");
        }

        return claims;
    }
}
