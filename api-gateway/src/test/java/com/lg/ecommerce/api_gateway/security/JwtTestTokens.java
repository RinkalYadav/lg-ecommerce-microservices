package com.lg.ecommerce.api_gateway.security;

import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;

import javax.crypto.spec.SecretKeySpec;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;

/** Deterministic fixture only; never use these bytes in a running service. */
public final class JwtTestTokens {

    public static final String ISSUER = "lg-ecommerce-user-service";
    private static final byte[] KEY_BYTES = new byte[64];

    static {
        for (int i = 0; i < KEY_BYTES.length; i++) {
            KEY_BYTES[i] = (byte) i;
        }
    }

    public static final String SECRET =
            Base64.getEncoder().encodeToString(KEY_BYTES);

    private JwtTestTokens() {
    }

    public static JwtBuilder builderWithout(String omitted) {
        Instant now = Instant.now();
        JwtBuilder builder = Jwts.builder();

        if (!"sub".equals(omitted)) {
            builder.subject("rahul@example.com");
        }
        if (!"role".equals(omitted)) {
            builder.claim("role", "CUSTOMER");
        }
        if (!"iss".equals(omitted)) {
            builder.issuer(ISSUER);
        }
        if (!"iat".equals(omitted)) {
            builder.issuedAt(Date.from(now.minusSeconds(5)));
        }
        if (!"exp".equals(omitted)) {
            builder.expiration(Date.from(now.plusSeconds(600)));
        }
        return builder;
    }

    public static JwtBuilder builder() {
        return builderWithout("");
    }

    public static String sign(JwtBuilder builder) {
        return builder.signWith(
                new SecretKeySpec(KEY_BYTES, "HmacSHA256"),
                Jwts.SIG.HS256).compact();
    }

    public static String valid() {
        return sign(builder());
    }

    public static String role(String role) {
        return sign(builder().claim("role", role));
    }

    public static String expired() {
        return sign(builder()
                .issuedAt(Date.from(Instant.now().minusSeconds(120)))
                .expiration(Date.from(Instant.now().minusSeconds(60))));
    }

    public static String wrongKey() {
        byte[] otherKey = new byte[64];
        Arrays.fill(otherKey, (byte) 7);
        return builder().signWith(
                new SecretKeySpec(otherKey, "HmacSHA256"),
                Jwts.SIG.HS256).compact();
    }

    public static String wrongIssuer() {
        return sign(builder().issuer("another-issuer"));
    }

    public static String wrongAlgorithm() {
        return builder().signWith(
                new SecretKeySpec(KEY_BYTES, "HmacSHA384"),
                Jwts.SIG.HS384).compact();
    }

    public static String tampered() {
        String token = valid();
        int signatureStart = token.lastIndexOf('.') + 1;
        char replacement =
                token.charAt(signatureStart) == 'A' ? 'B' : 'A';
        return token.substring(0, signatureStart)
                + replacement + token.substring(signatureStart + 1);
    }
}
