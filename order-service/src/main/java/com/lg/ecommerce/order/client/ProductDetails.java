package com.lg.ecommerce.order.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
@JsonIgnoreProperties(ignoreUnknown=true)
public record ProductDetails(Long id,String name,String sku,Long sellerId,BigDecimal price,String currency,String status,Category category){
    @JsonIgnoreProperties(ignoreUnknown=true) public record Category(Long id,String name){}
    public boolean visible(){return "ACTIVE".equals(status);}
    public boolean supports(String currency){return currency.equals(this.currency);}
}
