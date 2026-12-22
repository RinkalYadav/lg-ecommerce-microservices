package com.lg.ecommerce.inventory.client;

import com.lg.ecommerce.inventory.security.ServiceTokens;
import com.lg.ecommerce.inventory.exception.InventoryException;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Set;
@Component
public class ProductClient {
    private final RestClient client;
    private final ServiceTokens tokens;
    private final MeterRegistry meters;
    public ProductClient(@LoadBalanced RestClient.Builder builder,ServiceTokens tokens,MeterRegistry meters){
        client=builder.clone().baseUrl("http://product-service").build();this.tokens=tokens;this.meters=meters;
    }
    public ProductMetadata metadata(long id){
        ProductMetadata p;
        try{p=client.get().uri("/api/products/internal/{id}/inventory-metadata",id).headers(h->h.setBearerAuth(tokens.productToken())).retrieve().body(ProductMetadata.class);}
        catch(RestClientResponseException e){if(e.getStatusCode().value()==404)throw InventoryException.missing("Product not found");throw unavailable();}
        catch(RestClientException|IllegalStateException e){throw unavailable();}
        if(p==null||p.productId()==null||p.productId()!=id||p.sellerId()==null||p.sellerId()<=0||p.status()==null||!Set.of("ACTIVE","INACTIVE","DELETED").contains(p.status())||p.categoryActive()==null)throw unavailable();
        return p;
    }
    public void visible(long id){if(!metadata(id).visible())throw InventoryException.missing("Product not found");}
    private InventoryException unavailable(){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Product Service verification unavailable");meters.counter("inventory.downstream.failures","service","product").increment();return InventoryException.unavailable("Product Service unavailable");}
}
