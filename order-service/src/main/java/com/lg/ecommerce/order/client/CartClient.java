package com.lg.ecommerce.order.client;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.lg.ecommerce.order.exception.OrderException;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
@Component
public class CartClient {
 private final RestClient client; private final DownstreamErrors errors;
 public CartClient(@LoadBalanced RestClient.Builder builder,DownstreamErrors errors){client=builder.clone().baseUrl("http://cart-service").build();this.errors=errors;}
 @JsonIgnoreProperties(ignoreUnknown=true) public record Item(Long productId,Integer quantity,BigDecimal currentUnitPrice,String currency,Boolean available){}
 @JsonIgnoreProperties(ignoreUnknown=true) public record Snapshot(Long cartId,Long cartVersion,List<Item> items,Integer distinctItemCount,Long totalQuantity,BigDecimal totalAmount,String currency,Boolean pricingComplete,Boolean availabilityComplete,Boolean allItemsAvailable){}
 @JsonIgnoreProperties(ignoreUnknown=true) public record ValidationItem(Long productId,Integer requestedQuantity,Boolean available,String status){}
 @JsonIgnoreProperties(ignoreUnknown=true) public record Validation(Boolean valid,Long cartVersion,Boolean pricingComplete,Boolean availabilityComplete,Boolean allItemsAvailable,List<ValidationItem> items){}
 public Snapshot get(String bearer){
  long start=System.nanoTime();
  try{var r=client.get().uri("/api/cart").headers(h->h.setBearerAuth(bearer)).retrieve().body(Snapshot.class);
   if(r==null||r.items()==null||r.pricingComplete()==null||r.availabilityComplete()==null||r.allItemsAvailable()==null||r.distinctItemCount()==null||r.totalQuantity()==null)throw errors.unavailable("Cart");return r;
  }catch(RestClientResponseException e){throw mapped(e);}catch(RestClientException|IllegalStateException e){throw errors.unavailable("Cart");}finally{errors.timed("cart","get",start);}
 }
 public Validation validate(String bearer){
  long start=System.nanoTime();
  try{var r=client.post().uri("/api/cart/validate").headers(h->h.setBearerAuth(bearer)).retrieve().body(Validation.class);
   if(r==null||r.valid()==null||r.items()==null||r.pricingComplete()==null||r.availabilityComplete()==null||r.allItemsAvailable()==null)throw errors.unavailable("Cart");return r;
  }catch(RestClientResponseException e){throw mapped(e);}catch(RestClientException|IllegalStateException e){throw errors.unavailable("Cart");}finally{errors.timed("cart","validate",start);}
 }
 private OrderException mapped(RestClientResponseException e){return switch(e.getStatusCode().value()){case 401->new OrderException(401,"Invalid account");case 403->OrderException.forbidden();case 409->OrderException.conflict("Cart changed; refresh cart");default->errors.unavailable("Cart");};}
}
