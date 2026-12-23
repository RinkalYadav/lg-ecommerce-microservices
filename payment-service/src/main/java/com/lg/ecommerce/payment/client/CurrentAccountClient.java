package com.lg.ecommerce.payment.client;

import com.lg.ecommerce.payment.security.CurrentAccount;
import com.lg.ecommerce.payment.exception.PaymentException;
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
        long start=System.nanoTime();
        try{a=client.get().uri("/api/users/me").headers(h->h.setBearerAuth(token)).retrieve().body(CurrentAccount.class);}
        catch(RestClientResponseException e){if(Set.of(401,403,404).contains(e.getStatusCode().value()))throw new PaymentException(401,"Invalid account");throw errors.unavailable("User");}
        catch(RestClientException|IllegalStateException e){throw errors.unavailable("User");}
        finally{errors.timed("user","verify",start);}
        if(a==null||a.id()==null||a.id()<=0||a.email()==null||a.role()==null||a.enabled()==null||!Set.of("CUSTOMER","SELLER","ADMIN").contains(a.role()))throw errors.unavailable("User");
        if(!a.enabled()||!subject.equals(a.email()))throw new PaymentException(401,"Invalid account");
        if(!Set.of("CUSTOMER","ADMIN").contains(a.role()))throw PaymentException.forbidden();
        return a;
    }
}
