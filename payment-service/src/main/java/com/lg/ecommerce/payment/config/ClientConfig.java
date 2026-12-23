package com.lg.ecommerce.payment.config;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
@Configuration
public class ClientConfig {
    @Bean @Primary public RestClient.Builder restClientBuilder(){return RestClient.builder();}
    @Bean @LoadBalanced public RestClient.Builder serviceRestClientBuilder(@Value("${payment.downstream.connect-timeout-ms:2000}")long connect,@Value("${payment.downstream.read-timeout-ms:3000}")long read){
        if(connect<1||read<1)throw new IllegalArgumentException("Invalid downstream timeout");
        var http=HttpClient.newBuilder().connectTimeout(Duration.ofMillis(connect)).followRedirects(HttpClient.Redirect.NEVER).build();
        var factory=new JdkClientHttpRequestFactory(http);factory.setReadTimeout(Duration.ofMillis(read));
        return RestClient.builder().requestFactory(factory);
    }
}
