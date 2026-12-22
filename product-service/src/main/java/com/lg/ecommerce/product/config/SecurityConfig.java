package com.lg.ecommerce.product.config;

import com.lg.ecommerce.product.client.CurrentAccountClient;
import com.lg.ecommerce.product.security.*;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.*;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    AuthenticationManager authenticationManager() {
        return authentication -> { throw new BadCredentialsException("Bearer only"); };
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, AuthenticationManager manager,
            JwtValidationService jwt, CurrentAccountClient accounts,
            RestAuthenticationEntryPoint entryPoint, RestAccessDeniedHandler denied,
            @Value("${springdoc.api-docs.enabled:false}") boolean docs,
            @Value("${springdoc.swagger-ui.enabled:false}") boolean ui,
            @Value("${inventory.metadata.secret:}") String metadataSecret,
            @Value("${inventory.metadata.issuer:lg-ecommerce-internal}") String metadataIssuer,
            @Value("${jwt.secret}") String userSecret) throws Exception {

        var p = PathPatternRequestMatcher.withDefaults();
        List<RequestMatcher> publicPaths = new ArrayList<>(List.of(
                p.matcher(HttpMethod.GET, "/api/products"),
                p.matcher(HttpMethod.GET, "/api/products/search"),
                p.matcher(HttpMethod.GET, "/api/products/{id:[0-9]+}"),
                p.matcher(HttpMethod.GET, "/api/categories"),
                p.matcher(HttpMethod.GET, "/api/categories/{id:[0-9]+}"),
                p.matcher(HttpMethod.GET, "/actuator/health"),
                p.matcher(HttpMethod.GET, "/actuator/health/liveness"),
                p.matcher(HttpMethod.GET, "/actuator/health/readiness")));
        // Local developer Prometheus only; never trust X-Forwarded-For.
        RequestMatcher localMetrics = req -> p.matcher(HttpMethod.GET, "/actuator/prometheus").matches(req)
                && Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1").contains(req.getRemoteAddr());
        publicPaths.add(localMetrics);
        if (docs) {
            publicPaths.add(p.matcher(HttpMethod.GET, "/v3/api-docs"));
            publicPaths.add(p.matcher(HttpMethod.GET, "/v3/api-docs/**"));
            publicPaths.add(p.matcher(HttpMethod.GET, "/v3/api-docs.yaml"));
        }
        if (ui && docs) {
            publicPaths.add(p.matcher(HttpMethod.GET, "/swagger-ui.html"));
            publicPaths.add(p.matcher(HttpMethod.GET, "/swagger-ui/**"));
        }
        RequestMatcher publicEndpoints = new OrRequestMatcher(publicPaths);
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwt, accounts, entryPoint, publicEndpoints);

        http.csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authenticationManager(manager)
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(InventoryMetadataAuthentication.PATH).hasAuthority("product:inventory-metadata")
                        .requestMatchers("/api/products/internal/**").denyAll()
                        .requestMatchers(publicEndpoints).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/products/test", "/actuator/info").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/products/my-products").hasRole("SELLER")
                        .requestMatchers(HttpMethod.GET, "/api/products/admin", "/api/categories/admin").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/products").hasRole("SELLER")
                        .requestMatchers(HttpMethod.PUT, "/api/products/{id}").hasRole("SELLER")
                        .requestMatchers(HttpMethod.DELETE, "/api/products/{id}").hasAnyRole("SELLER", "ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/products/{id}/status").hasAnyRole("SELLER", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/categories").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/categories/{id}").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/categories/{id}").hasRole("ADMIN")
                        .anyRequest().denyAll())
                .exceptionHandling(ex -> ex.authenticationEntryPoint(entryPoint).accessDeniedHandler(denied))
                .addFilterBefore(filter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new InventoryMetadataAuthentication(metadataSecret, metadataIssuer, userSecret), JwtAuthenticationFilter.class);
        return http.build();
    }
}
