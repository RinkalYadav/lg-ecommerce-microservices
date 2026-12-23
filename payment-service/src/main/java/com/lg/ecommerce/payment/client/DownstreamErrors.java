package com.lg.ecommerce.payment.client;

import com.lg.ecommerce.payment.exception.PaymentException;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.slf4j.LoggerFactory;
@Component
public class DownstreamErrors {
    private final MeterRegistry metrics;
    public DownstreamErrors(MeterRegistry metrics){this.metrics=metrics;}
    public void timed(String service,String operation,long start){metrics.timer("payment.downstream.duration","service",service,"operation",operation).record(System.nanoTime()-start,java.util.concurrent.TimeUnit.NANOSECONDS);}
    public PaymentException unavailable(String service){
        metrics.counter("payment.downstream.failures","service",service).increment();
        LoggerFactory.getLogger(DownstreamErrors.class).warn("{} service verification unavailable",service);
        return PaymentException.unavailable(service+" Service unavailable");
    }
}
