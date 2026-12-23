package com.lg.ecommerce.order.config;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
@Component
public record OrderSettings(int maxItems,int maxItemQuantity,int maxTotalQuantity,String currency,int leaseSeconds,int batchSize,int maxSteps,int retrySeconds) {
    public OrderSettings(@Value("${order.max-items:50}")int maxItems,
      @Value("${order.max-quantity-per-item:99}")int maxItemQuantity,@Value("${order.max-total-quantity:500}")int maxTotalQuantity,
      @Value("${order.currency:INR}")String currency,@Value("${order.recovery.lease-seconds:30}")int leaseSeconds,
      @Value("${order.recovery.batch-size:100}")int batchSize,@Value("${order.recovery.max-steps:160}")int maxSteps,
      @Value("${order.recovery.retry-seconds:5}")int retrySeconds){
        if(maxItems<1||maxItems>50||maxItemQuantity<1||maxItemQuantity>1000000||maxTotalQuantity<1||maxTotalQuantity>1000000||
          !"INR".equals(currency)||leaseSeconds<15||leaseSeconds>600||batchSize<1||batchSize>1000||maxSteps<1||maxSteps>500||retrySeconds<1||retrySeconds>300)throw new IllegalArgumentException("Invalid order settings");
        this.maxItems=maxItems;this.maxItemQuantity=maxItemQuantity;this.maxTotalQuantity=maxTotalQuantity;this.currency=currency;
        this.leaseSeconds=leaseSeconds;this.batchSize=batchSize;this.maxSteps=maxSteps;this.retrySeconds=retrySeconds;
    }
}
