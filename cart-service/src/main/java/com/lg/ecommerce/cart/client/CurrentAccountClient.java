package com.lg.ecommerce.cart.client;

import com.lg.ecommerce.cart.security.CurrentAccount;
import com.lg.ecommerce.cart.exception.CartException;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestClientException;
import java.util.Set;
@Component
public class CurrentAccountClient {
    private final RestClient client;
    private final DownstreamErrors errors;
    public CurrentAccountClient(@LoadBalanced RestClient.Builder builder,DownstreamErrors errors){client=builder.clone().baseUrl("http://user-service").build();this.errors=errors;}
    public CurrentAccount verify(String token,String subject){
        CurrentAccount a;
        try{a=client.get().uri("/api/users/me").headers(h->h.setBearerAuth(token)).retrieve().body(CurrentAccount.class);}
        catch(RestClientResponseException e){if(Set.of(401,403,404).contains(e.getStatusCode().value()))throw new CartException(401,"Invalid account");throw errors.unavailable("User");}
        catch(RestClientException|IllegalStateException e){throw errors.unavailable("User");}
        if(a==null||a.id()==null||a.id()<=0||a.email()==null||a.role()==null||a.enabled()==null||!Set.of("CUSTOMER","SELLER","ADMIN").contains(a.role()))throw errors.unavailable("User");
        if(!a.enabled()||!subject.equals(a.email()))throw new CartException(401,"Invalid account");
        if(!"CUSTOMER".equals(a.role()))throw CartException.forbidden();
        return a;
    }
}
