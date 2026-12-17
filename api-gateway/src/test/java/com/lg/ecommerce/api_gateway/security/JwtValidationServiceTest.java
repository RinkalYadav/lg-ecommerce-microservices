package com.lg.ecommerce.api_gateway.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtValidationServiceTest {

    private final JwtValidationService service =
            new JwtValidationService(
                    JwtTestTokens.SECRET, JwtTestTokens.ISSUER);

    @Test
    void shouldValidateSignedToken() {
        Claims claims = service.validateToken(JwtTestTokens.valid());

        assertThat(claims.getSubject()).isEqualTo("rahul@example.com");
        assertThat(claims.get("role", String.class)).isEqualTo("CUSTOMER");
        assertThat(claims.getIssuer()).isEqualTo(JwtTestTokens.ISSUER);
        assertThat(claims.getExpiration()).isNotNull();
        assertThat(claims.getIssuedAt()).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "SELLER", "ADMIN"})
    void shouldValidateAllSignedRolesWithoutMakingRoleDecisions(String role) {
        assertThat(service.validateToken(JwtTestTokens.role(role))
                .get("role", String.class)).isEqualTo(role);
    }

    @Test
    void shouldRejectExpiredToken() {
        assertInvalid(JwtTestTokens.expired());
    }

    @Test
    void shouldRejectMalformedToken() {
        assertInvalid("not-a-jwt");
    }

    @Test
    void shouldRejectTamperedToken() {
        assertInvalid(JwtTestTokens.tampered());
    }

    @Test
    void shouldRejectWrongKey() {
        assertInvalid(JwtTestTokens.wrongKey());
    }

    @Test
    void shouldRejectWrongIssuer() {
        assertInvalid(JwtTestTokens.wrongIssuer());
    }

    @Test
    void shouldRejectUnsupportedAlgorithm() {
        assertInvalid(JwtTestTokens.wrongAlgorithm());
    }

    @Test
    void shouldRejectUnsignedToken() {
        assertInvalid(JwtTestTokens.builder().compact());
    }

    @ParameterizedTest
    @ValueSource(strings = {"sub", "role", "iss", "exp", "iat"})
    void shouldRejectMissingRequiredClaim(String claim) {
        assertInvalid(JwtTestTokens.sign(
                JwtTestTokens.builderWithout(claim)));
    }

    @Test
    void shouldRejectBlankRole() {
        assertInvalid(JwtTestTokens.sign(
                JwtTestTokens.builder().claim("role", " ")));
    }

    @Test
    void shouldRejectNonStringRole() {
        assertInvalid(JwtTestTokens.sign(
                JwtTestTokens.builder().claim("role", 1)));
    }

    @Test
    void shouldRejectBlankSubject() {
        assertInvalid(JwtTestTokens.sign(
                JwtTestTokens.builder().subject(" ")));
    }

    @Test
    void shouldFailForNullSecret() {
        assertThatThrownBy(() -> new JwtValidationService(
                null, JwtTestTokens.ISSUER))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldFailForBlankIssuer() {
        assertThatThrownBy(() -> new JwtValidationService(
                JwtTestTokens.SECRET, " "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "invalid%%%base64", "AQID"})
    void shouldFailContextStartupForInvalidSecret(String secret) {
        new ApplicationContextRunner()
                .withUserConfiguration(JwtValidationService.class)
                .withPropertyValues(
                        "jwt.secret=" + secret,
                        "jwt.issuer=" + JwtTestTokens.ISSUER)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void shouldFailContextStartupWithoutSecret() {
        new ApplicationContextRunner()
                .withInitializer(context -> {
                    // Ignore any developer-machine JWT_SECRET environment variable.
                    context.getEnvironment().getPropertySources().remove(
                            StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
                    context.getEnvironment().getPropertySources().remove(
                            StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
                })
                .withUserConfiguration(JwtValidationService.class)
                .withPropertyValues(
                        "jwt.issuer=" + JwtTestTokens.ISSUER)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void shouldStartContextWithValidSecret() {
        new ApplicationContextRunner()
                .withUserConfiguration(JwtValidationService.class)
                .withPropertyValues(
                        "jwt.secret=" + JwtTestTokens.SECRET,
                        "jwt.issuer=" + JwtTestTokens.ISSUER)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(
                            JwtValidationService.class);
                });
    }

    private void assertInvalid(String token) {
        assertThatThrownBy(() -> service.validateToken(token))
                .isInstanceOfAny(JwtException.class,
                        IllegalArgumentException.class);
    }
}
