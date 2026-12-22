package com.lg.ecommerce.product.client;

import com.lg.ecommerce.product.security.CurrentAccount;
import com.lg.ecommerce.product.exception.*;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import java.util.Set;

@Component
public class CurrentAccountClient {
    private final RestClient client;

    public CurrentAccountClient(@LoadBalanced RestClient.Builder builder) {
        this.client = builder.baseUrl("http://user-service").build();
    }

    public CurrentAccount verify(String token, String subject) {
        CurrentAccount account;
        try {
            account = client.get().uri("/api/users/me")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve().body(CurrentAccount.class);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 401 || ex.getStatusCode().value() == 403) {
                throw new AccountInvalidException();
            }
            throw new AccountUnavailableException();
        } catch (RestClientException | IllegalStateException ex) {
            throw new AccountUnavailableException();
        }
        if (account == null || account.id() == null || account.id() <= 0
                || account.email() == null || account.role() == null
                || !Set.of("CUSTOMER", "SELLER", "ADMIN").contains(account.role())) {
            throw new AccountUnavailableException();
        }
        if (!account.enabled() || !subject.equals(account.email())) {
            throw new AccountInvalidException();
        }
        return account;
    }
}
