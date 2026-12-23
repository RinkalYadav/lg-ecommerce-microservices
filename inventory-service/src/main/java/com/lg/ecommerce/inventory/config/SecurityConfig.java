package com.lg.ecommerce.inventory.config;

import com.lg.ecommerce.inventory.security.*;
import com.lg.ecommerce.inventory.client.CurrentAccountClient;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.*;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.*;
import java.util.*;

@Configuration @EnableWebSecurity @EnableMethodSecurity
public class SecurityConfig {
    @Bean AuthenticationManager authenticationManager(){return a->{throw new BadCredentialsException("Bearer only");};}
    @Bean SecurityFilterChain chain(HttpSecurity http,AuthenticationManager manager,JwtValidationService jwt,ServiceTokens services,CurrentAccountClient accounts,
          @Value("${springdoc.api-docs.enabled:false}")boolean docs,@Value("${springdoc.swagger-ui.enabled:false}")boolean ui)throws Exception{
        var p=PathPatternRequestMatcher.withDefaults();
        List<RequestMatcher> paths=new ArrayList<>(List.of(p.matcher(HttpMethod.GET,"/api/inventory/{id:[0-9]+}/availability"),
             p.matcher(HttpMethod.GET,"/actuator/health"),p.matcher(HttpMethod.GET,"/actuator/health/liveness"),p.matcher(HttpMethod.GET,"/actuator/health/readiness")));
        paths.add(r->p.matcher(HttpMethod.GET,"/actuator/prometheus").matches(r)&&Set.of("127.0.0.1","::1","0:0:0:0:0:0:0:1").contains(r.getRemoteAddr()));
        if(docs){paths.add(p.matcher(HttpMethod.GET,"/v3/api-docs"));paths.add(p.matcher(HttpMethod.GET,"/v3/api-docs/**"));paths.add(p.matcher(HttpMethod.GET,"/v3/api-docs.yaml"));}
        if(docs&&ui){paths.add(p.matcher(HttpMethod.GET,"/swagger-ui.html"));paths.add(p.matcher(HttpMethod.GET,"/swagger-ui/**"));}
        var allowed=new OrRequestMatcher(paths);
        http.csrf(AbstractHttpConfigurer::disable).formLogin(AbstractHttpConfigurer::disable).httpBasic(AbstractHttpConfigurer::disable).logout(AbstractHttpConfigurer::disable)
          .requestCache(AbstractHttpConfigurer::disable).sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS)).authenticationManager(manager)
          .authorizeHttpRequests(a->a.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll().requestMatchers(allowed).permitAll()
             .requestMatchers(HttpMethod.POST,"/api/inventory/internal/reservations").hasAuthority("inventory:reserve")
             .requestMatchers(HttpMethod.POST,"/api/inventory/internal/reservations/{id}/confirm").hasAuthority("inventory:confirm")
             .requestMatchers(HttpMethod.POST,"/api/inventory/internal/reservations/abort").hasAuthority("inventory:release")
             .requestMatchers(HttpMethod.POST,"/api/inventory/internal/reservations/{id}/release").hasAuthority("inventory:release")
             .requestMatchers(HttpMethod.GET,"/api/inventory/internal/reservations/{id}").hasAuthority("inventory:read")
             .requestMatchers("/api/inventory/internal/**").denyAll()
             .requestMatchers(HttpMethod.GET,"/api/inventory/test","/actuator/info").hasAnyRole("CUSTOMER","SELLER","ADMIN")
             .requestMatchers(HttpMethod.POST,"/api/inventory/availability/batch").hasAnyAuthority("ROLE_CUSTOMER","ROLE_SELLER","ROLE_ADMIN","inventory:availability")
             .requestMatchers(HttpMethod.GET,"/api/inventory/my-inventory").hasRole("SELLER")
             .requestMatchers(HttpMethod.GET,"/api/inventory/admin").hasRole("ADMIN")
             .requestMatchers(HttpMethod.GET,"/api/inventory/{id:[0-9]+}").hasAnyAuthority("ROLE_SELLER","ROLE_ADMIN","inventory:stock-read")
             .requestMatchers(HttpMethod.GET,"/api/inventory/{id:[0-9]+}/movements").hasAnyRole("SELLER","ADMIN")
             .requestMatchers(HttpMethod.POST,"/api/inventory","/api/inventory/{id:[0-9]+}/stock/add","/api/inventory/{id:[0-9]+}/stock/remove").hasAnyRole("SELLER","ADMIN")
             .anyRequest().denyAll()).exceptionHandling(e->e.authenticationEntryPoint((r,s,x)->AuthenticationFilter.error(s,401)).accessDeniedHandler((r,s,x)->AuthenticationFilter.error(s,403)))
          .addFilterBefore(new AuthenticationFilter(jwt,services,accounts,allowed),UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
