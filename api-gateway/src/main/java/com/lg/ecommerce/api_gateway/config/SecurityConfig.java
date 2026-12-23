package com.lg.ecommerce.api_gateway.config;

import com.lg.ecommerce.api_gateway.security.IdentityHeaderFilter;
import com.lg.ecommerce.api_gateway.security.JwtAuthenticationFilter;
import com.lg.ecommerce.api_gateway.security.JwtValidationService;
import com.lg.ecommerce.api_gateway.security.RestAccessDeniedHandler;
import com.lg.ecommerce.api_gateway.security.RestAuthenticationEntryPoint;

import jakarta.servlet.DispatcherType;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public AuthenticationManager authenticationManager() {
        // No username/password authentication or generated default user.
        // JWT authentication is performed exclusively by our filter.
        return authentication -> {
            throw new BadCredentialsException(
                    "Only Bearer token authentication is supported");
        };
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            AuthenticationManager authenticationManager,
            JwtValidationService jwtValidationService,
            RestAuthenticationEntryPoint authenticationEntryPoint,
            RestAccessDeniedHandler accessDeniedHandler)
            throws Exception {

        PathPatternRequestMatcher.Builder paths =
                PathPatternRequestMatcher.withDefaults();

        RequestMatcher publicEndpoints = new OrRequestMatcher(
                paths.matcher(HttpMethod.POST, "/api/users/register"),
                paths.matcher(HttpMethod.POST, "/api/users/login"),
                paths.matcher(HttpMethod.GET, "/actuator/health"),
                paths.matcher(HttpMethod.GET, "/actuator/health/liveness"),
                paths.matcher(HttpMethod.GET, "/actuator/health/readiness"),
                paths.matcher(HttpMethod.GET, "/api/products"),
                paths.matcher(HttpMethod.GET, "/api/products/search"),
                paths.matcher(HttpMethod.GET, "/api/products/{id:[0-9]+}"),
                paths.matcher(HttpMethod.GET, "/api/categories"),
                paths.matcher(HttpMethod.GET, "/api/categories/{id:[0-9]+}"),
                paths.matcher(HttpMethod.GET, "/api/inventory/{id:[0-9]+}/availability"));

        JwtAuthenticationFilter jwtFilter =
                new JwtAuthenticationFilter(jwtValidationService,
                        authenticationEntryPoint, publicEndpoints);

        http
                // Reassess CSRF if cookie-based authentication is added.
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(
                        SessionCreationPolicy.STATELESS))
                .authenticationManager(authenticationManager)
                .authorizeHttpRequests(auth -> auth
                        // Permit only internal error dispatches so a gateway
                        // failure remains a 5xx, not a misleading 401.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/api/inventory/internal", "/api/inventory/internal/**",
                                "/api/products/internal", "/api/products/internal/**", "/api/orders/internal", "/api/orders/internal/**").denyAll()
                        .requestMatchers(publicEndpoints).permitAll()

// Prevent external access to internal Eureka routes
                        .requestMatchers("/eureka-test", "/eureka-test/**").denyAll()

                        .anyRequest().authenticated())
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .addFilterBefore(jwtFilter,
                        UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new IdentityHeaderFilter(),
                        JwtAuthenticationFilter.class);

        return http.build();
    }
}
