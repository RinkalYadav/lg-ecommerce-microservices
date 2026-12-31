package com.lg.ecommerce.order.client;

import com.lg.ecommerce.order.exception.OrderException;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.Set;
@Component
public class ProductClient {
    private final RestClient client;
    private final DownstreamErrors errors;
    public ProductClient(@LoadBalanced RestClient.Builder builder,DownstreamErrors errors){client=builder.clone().baseUrl("http://product-service").build();this.errors=errors;}
    public Optional<ProductDetails> lookup(long id){
        ProductDetails p;
        long start=System.nanoTime();
        try{p=client.get().uri("/api/products/{id}",id).header("Cache-Control","no-cache").retrieve().body(ProductDetails.class);}
        catch(RestClientResponseException e){if(e.getStatusCode().value()==404)return Optional.empty();throw errors.unavailable("Product");}
        catch(RestClientException|IllegalStateException e){throw errors.unavailable("Product");}
        finally{errors.timed("product","lookup",start);}
        if(p==null||p.id()==null||p.id()!=id||p.status()==null||!Set.of("ACTIVE","INACTIVE","DELETED").contains(p.status()))throw errors.unavailable("Product");
        if(!p.visible())return Optional.empty();
        if(p.sellerId()==null||p.sellerId()<=0||p.name()==null||p.name().isBlank()||p.name().length()>200||p.sku()==null||p.sku().isBlank()||p.sku().length()>50
            ||p.currency()==null||!p.currency().matches("[A-Z]{3}")||p.price()==null||p.price().signum()<=0||p.category()==null||p.category().id()==null||p.category().id()<=0||p.category().name()==null)
            throw errors.unavailable("Product");
        BigDecimal price;
        try{price=p.price().setScale(2,RoundingMode.UNNECESSARY);if(price.precision()>12)throw new ArithmeticException();}
        catch(ArithmeticException ex){throw errors.unavailable("Product");}
        return Optional.of(new ProductDetails(p.id(),p.name(),p.sku(),p.sellerId(),price,p.currency(),p.status(),p.category()));
    }
}
