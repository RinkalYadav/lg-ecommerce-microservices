package com.lg.ecommerce.cart.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.lg.ecommerce.cart.enums.AvailabilityStatus;
import com.lg.ecommerce.cart.exception.CartException;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import java.util.*;
@Component
public class InventoryClient {
    private final RestClient client;
    private final DownstreamErrors errors;
    public InventoryClient(@LoadBalanced RestClient.Builder builder,DownstreamErrors errors){client=builder.clone().baseUrl("http://inventory-service").build();this.errors=errors;}
    public record Requested(long productId,int quantity){}
    public record BatchRequest(List<Requested> items){}
    @JsonIgnoreProperties(ignoreUnknown=true) public record Availability(Long productId,Integer requestedQuantity,Boolean available,String availabilityStatus){}
    @JsonIgnoreProperties(ignoreUnknown=true) public record BatchResponse(Boolean allAvailable,List<Availability> items){}
    public record Stock(AvailabilityStatus status,Boolean available){}
    public Stock single(long id,int qty,String bearer){
        Availability a;
        try{a=client.get().uri(b->b.path("/api/inventory/{id}/availability").queryParam("quantity",qty).build(id))
             .headers(h->h.setBearerAuth(bearer)).retrieve().body(Availability.class);}
        catch(RestClientResponseException e){if(e.getStatusCode().value()==404)return new Stock(AvailabilityStatus.PRODUCT_UNAVAILABLE,false);throw errors.unavailable("Inventory");}
        catch(RestClientException|IllegalStateException e){throw errors.unavailable("Inventory");}
        return checked(a,id,qty);
    }
    public Map<Long,Stock> batch(List<Requested> requested,String bearer){
        if(requested.isEmpty())return Map.of();
        if(requested.size()>50)throw CartException.conflict("Cart exceeds supported availability batch size");
        Map<Long,Integer> expected=new LinkedHashMap<>();
        for(var item:requested)if(expected.put(item.productId(),item.quantity())!=null)throw CartException.bad("Duplicate product ID");
        BatchResponse response;
        try{response=client.post().uri("/api/inventory/availability/batch").headers(h->h.setBearerAuth(bearer)).body(new BatchRequest(requested)).retrieve().body(BatchResponse.class);}
        catch(RestClientResponseException e){
            // Sprint 5 batch is all-or-nothing on a Product 404. Recheck visible items individually, bounded by 50.
            if(e.getStatusCode().value()==404){
                Map<Long,Stock> fallback=new LinkedHashMap<>();
                for(var item:requested)fallback.put(item.productId(),single(item.productId(),item.quantity(),bearer));
                return fallback;
            }
            throw errors.unavailable("Inventory");
        }catch(RestClientException|IllegalStateException e){throw errors.unavailable("Inventory");}
        if(response==null||response.allAvailable()==null||response.items()==null||response.items().size()!=requested.size())throw errors.unavailable("Inventory");
        Map<Long,Stock> results=new HashMap<>();
        for(var a:response.items()){
            if(a==null||a.productId()==null||!expected.containsKey(a.productId())||results.containsKey(a.productId()))throw errors.unavailable("Inventory");
            results.put(a.productId(),checked(a,a.productId(),expected.get(a.productId())));
        }
        if(response.allAvailable()!=results.values().stream().allMatch(x->Boolean.TRUE.equals(x.available())))throw errors.unavailable("Inventory");
        return results;
    }
    private Stock checked(Availability a,long id,int qty){
        if(a==null||a.productId()==null||a.productId()!=id||a.requestedQuantity()==null||a.requestedQuantity()!=qty||a.available()==null||a.availabilityStatus()==null)
            throw errors.unavailable("Inventory");
        return switch(a.availabilityStatus()){
            case "IN_STOCK" -> {if(!a.available())throw errors.unavailable("Inventory");yield new Stock(AvailabilityStatus.AVAILABLE,true);}
            case "OUT_OF_STOCK" -> {if(a.available())throw errors.unavailable("Inventory");yield new Stock(qty==1?AvailabilityStatus.OUT_OF_STOCK:AvailabilityStatus.INSUFFICIENT_STOCK,false);}
            case "NOT_INITIALIZED" -> {if(a.available())throw errors.unavailable("Inventory");yield new Stock(AvailabilityStatus.INVENTORY_NOT_INITIALIZED,false);}
            default -> throw errors.unavailable("Inventory");
        };
    }
}
