package com.lg.ecommerce.payment.config;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
@Component
public record PaymentSettings(int minimumSeconds,int leaseSeconds,int batchSize,long retryMs,boolean recover){
 public PaymentSettings(@Value("${payment.minimum-window-seconds:60}")int minimumSeconds,@Value("${payment.recovery.lease-seconds:60}")int leaseSeconds,@Value("${payment.recovery.batch-size:100}")int batchSize,@Value("${payment.recovery.retry-base-ms:5000}")long retryMs,@Value("${payment.recovery.enabled:true}")boolean recover){
  if(minimumSeconds<1||minimumSeconds>900||leaseSeconds<15||leaseSeconds>600||batchSize<1||batchSize>1000||retryMs<1000||retryMs>300000)throw new IllegalArgumentException("Invalid payment settings");
  this.minimumSeconds=minimumSeconds;this.leaseSeconds=leaseSeconds;this.batchSize=batchSize;this.retryMs=retryMs;this.recover=recover;
 }
}
