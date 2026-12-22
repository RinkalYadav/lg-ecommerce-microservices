package com.lg.ecommerce.cart.client;

import com.lg.ecommerce.cart.exception.CartException;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.slf4j.LoggerFactory;
@Component
public class DownstreamErrors {
    private final MeterRegistry metrics;
    public DownstreamErrors(MeterRegistry metrics){this.metrics=metrics;}
    public CartException unavailable(String service){
        metrics.counter("cart.downstream.failures","service",service).increment();
        LoggerFactory.getLogger(DownstreamErrors.class).warn("{} service verification unavailable",service);
        return CartException.unavailable(service+" Service unavailable");
    }
}
