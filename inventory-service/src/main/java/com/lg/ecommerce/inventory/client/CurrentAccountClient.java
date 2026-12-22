package com.lg.ecommerce.inventory.client;

import com.lg.ecommerce.inventory.security.CurrentAccount;
import com.lg.ecommerce.inventory.exception.InventoryException;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Set;
@Component
public class CurrentAccountClient {
    private final RestClient client;
    private final MeterRegistry meters;
    public CurrentAccountClient(@LoadBalanced RestClient.Builder builder,MeterRegistry meters){
        this.client=builder.clone().baseUrl("http://user-service").build();this.meters=meters;
    }
    public CurrentAccount verify(String token,String subject){
        CurrentAccount a;
        try{a=client.get().uri("/api/users/me").headers(h->h.setBearerAuth(token)).retrieve().body(CurrentAccount.class);}
        catch(RestClientResponseException e){if(Set.of(401,403,404).contains(e.getStatusCode().value()))throw new InventoryException(401,"Invalid account");throw unavailable();}
        catch(RestClientException|IllegalStateException e){throw unavailable();}
        if(a==null||a.id()==null||a.id()<=0||a.email()==null||a.role()==null||!Set.of("CUSTOMER","SELLER","ADMIN").contains(a.role()))throw unavailable();
        if(!a.enabled()||!subject.equals(a.email()))throw new InventoryException(401,"Invalid account");
        return a;
    }
    private InventoryException unavailable(){org.slf4j.LoggerFactory.getLogger(getClass()).warn("User Service verification unavailable");meters.counter("inventory.downstream.failures","service","user").increment();return InventoryException.unavailable("User Service unavailable");}
}
