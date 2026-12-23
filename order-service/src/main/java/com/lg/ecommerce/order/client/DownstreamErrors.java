package com.lg.ecommerce.order.client;

import com.lg.ecommerce.order.exception.OrderException;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.slf4j.LoggerFactory;
@Component
public class DownstreamErrors {
    private final MeterRegistry metrics;
    public DownstreamErrors(MeterRegistry metrics){this.metrics=metrics;}
    public void timed(String service,String operation,long start){metrics.timer("order.downstream.duration","service",service,"operation",operation).record(System.nanoTime()-start,java.util.concurrent.TimeUnit.NANOSECONDS);}
    public OrderException unavailable(String service){
        metrics.counter("order.downstream.failures","service",service).increment();
        LoggerFactory.getLogger(DownstreamErrors.class).warn("{} service verification unavailable",service);
        return OrderException.unavailable(service+" Service unavailable");
    }
}
