package com.lg.ecommerce.order.config;

import com.lg.ecommerce.order.security.*;
import com.lg.ecommerce.order.client.CurrentAccountClient;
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
public class SecurityConfig{
    @Bean AuthenticationManager authenticationManager(){return a->{throw new BadCredentialsException("Bearer only");};}
    @Bean SecurityFilterChain chain(HttpSecurity http,AuthenticationManager manager,JwtValidationService jwt,CurrentAccountClient accounts,
      @Value("${payment.order.secret:}")String internalSecret,@Value("${jwt.secret}")String userSecret,@Value("${springdoc.api-docs.enabled:false}")boolean docs,@Value("${springdoc.swagger-ui.enabled:false}")boolean ui)throws Exception{
        var p=PathPatternRequestMatcher.withDefaults();
        List<RequestMatcher> paths=new ArrayList<>(List.of(p.matcher(HttpMethod.GET,"/actuator/health"),p.matcher(HttpMethod.GET,"/actuator/health/liveness"),p.matcher(HttpMethod.GET,"/actuator/health/readiness")));
        paths.add(r->p.matcher(HttpMethod.GET,"/actuator/prometheus").matches(r)&&Set.of("127.0.0.1","::1","0:0:0:0:0:0:0:1").contains(r.getRemoteAddr()));
        if(docs){paths.add(p.matcher(HttpMethod.GET,"/v3/api-docs"));paths.add(p.matcher(HttpMethod.GET,"/v3/api-docs/**"));paths.add(p.matcher(HttpMethod.GET,"/v3/api-docs.yaml"));}
        if(docs&&ui){paths.add(p.matcher(HttpMethod.GET,"/swagger-ui.html"));paths.add(p.matcher(HttpMethod.GET,"/swagger-ui/**"));}
        var allowed=new OrRequestMatcher(paths);
        var internal=new OrRequestMatcher(p.matcher("/api/orders/internal"),p.matcher("/api/orders/internal/**"));
        var devKafka = new OrRequestMatcher(
                p.matcher(
                        HttpMethod.POST,
                        "/api/orders/dev/kafka/publish"
                ),
                p.matcher(
                        HttpMethod.POST,
                        "/api/orders/dev/kafka/publish-json"
                )
        );

        RequestMatcher devKafkaAsync = request ->
                request.getDispatcherType() == DispatcherType.ASYNC
                        && devKafka.matches(request);
        http.csrf(AbstractHttpConfigurer::disable).formLogin(AbstractHttpConfigurer::disable).httpBasic(AbstractHttpConfigurer::disable).logout(AbstractHttpConfigurer::disable)
          .requestCache(AbstractHttpConfigurer::disable).sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS)).authenticationManager(manager)
          .authorizeHttpRequests(a->a.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll().requestMatchers(allowed).permitAll()
             .requestMatchers(internal).hasAuthority("TRUSTED_INTERNAL")
                  .requestMatchers(devKafkaAsync).permitAll()
                  .requestMatchers(devKafka).hasRole("CUSTOMER")
             .requestMatchers(HttpMethod.GET,"/api/orders","/api/orders/test","/api/orders/{orderNumber}","/api/orders/{orderNumber}/history","/actuator/info").hasRole("CUSTOMER")
             .requestMatchers(HttpMethod.POST,"/api/orders/checkout","/api/orders/{orderNumber}/cancel").hasRole("CUSTOMER")
             .anyRequest().denyAll()).exceptionHandling(e->e.authenticationEntryPoint((r,s,x)->AuthenticationFilter.error(s,401)).accessDeniedHandler((r,s,x)->AuthenticationFilter.error(s,403)))
          .addFilterBefore(new AuthenticationFilter(jwt,accounts,new OrRequestMatcher(allowed,internal)),UsernamePasswordAuthenticationFilter.class)
          .addFilterBefore(new InternalServiceFilter(internal,internalSecret,userSecret,jwt),UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
