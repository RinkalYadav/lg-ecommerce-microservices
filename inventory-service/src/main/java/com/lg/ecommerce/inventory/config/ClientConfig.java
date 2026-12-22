package com.lg.ecommerce.inventory.config;


import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class ClientConfig {

    // Normal HTTP communication, including Eureka
    @Bean
    @Primary
    public RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }

    // Load-balanced microservice communication
    @Bean
    @LoadBalanced
    public RestClient.Builder serviceRestClientBuilder(
            @Value("${inventory.client.connect-timeout}")
            Duration connectTimeout,

            @Value("${inventory.client.read-timeout}")
            Duration readTimeout) {

        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        JdkClientHttpRequestFactory factory =
                new JdkClientHttpRequestFactory(http);

        factory.setReadTimeout(readTimeout);

        return RestClient.builder()
                .requestFactory(factory);
    }
}
