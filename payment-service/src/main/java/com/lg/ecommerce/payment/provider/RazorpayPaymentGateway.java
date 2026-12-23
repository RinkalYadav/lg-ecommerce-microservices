package com.lg.ecommerce.payment.provider;
import com.lg.ecommerce.payment.exception.PaymentException;
import com.lg.ecommerce.payment.service.PaymentRules;
import java.net.http.HttpClient;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Function;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import tools.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
@Component
public class RazorpayPaymentGateway implements PaymentGateway {
 private final boolean enabled;private final String keyId,keySecret,webhookSecret;private final RestClient http;
 @org.springframework.beans.factory.annotation.Autowired
 public RazorpayPaymentGateway(@Value("${payment.provider.enabled:false}")boolean enabled,@Value("${payment.sandbox-only:true}")boolean sandbox,
 @Value("${payment.provider.key-id:}")String keyId,@Value("${payment.provider.key-secret:}")String secret,@Value("${payment.webhook.secret:}")String webhook,
 @Value("${payment.downstream.connect-timeout-ms:2000}")long connect,@Value("${payment.downstream.read-timeout-ms:5000}")long read){
  if(!sandbox||(!keyId.isBlank()&&!keyId.startsWith("rzp_test_"))||(enabled&&(!keyId.matches("rzp_test_[A-Za-z0-9]+")||secret.isBlank()||webhook.isBlank()||secret.equals(webhook))))throw new IllegalArgumentException("Razorpay Test Mode configuration required");
  this.enabled=enabled;this.keyId=keyId;this.keySecret=secret;this.webhookSecret=webhook;
  var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofMillis(connect)).followRedirects(HttpClient.Redirect.NEVER).build());
  factory.setReadTimeout(Duration.ofMillis(read));
  http=RestClient.builder().baseUrl("https://api.razorpay.com/v1").requestFactory(factory).defaultHeaders(h->{if(enabled)h.setBasicAuth(keyId,secret);}).build();
 }
 // Package-private HTTP injection for isolated adapter tests only.
 RazorpayPaymentGateway(RestClient client,String key,String secret,String webhook){this.http=client;this.keyId=key;this.keySecret=secret;this.webhookSecret=webhook;this.enabled=true;}
 public boolean enabled(){return enabled;}
 public String keyId(){return enabled?keyId:null;}
 private void check(){if(!enabled)throw unavailable();}
 private PaymentException unavailable(){return PaymentException.unavailable("Razorpay unavailable or outcome unresolved");}
 private JsonNode get(String path,Object... args){check();try{return http.get().uri(path,args).retrieve().body(JsonNode.class);}catch(RuntimeException e){throw unavailable();}}
 private JsonNode post(String path,Map<String,Object> data){check();try{return http.post().uri(path).body(data).retrieve().body(JsonNode.class);}catch(RuntimeException e){throw unavailable();}}
 private String field(JsonNode j,String k){if(j==null||!j.path(k).isString()||j.path(k).asText().isBlank())throw unavailable();return j.path(k).asText();}
 private long number(JsonNode j,String k){if(j==null||!j.path(k).isIntegralNumber()||!j.path(k).canConvertToLong()||j.path(k).asLong()<0)throw unavailable();return j.path(k).asLong();}
 private String id(JsonNode j,String k,String prefix){String id=field(j,k);if(!PaymentRules.providerId(id,prefix))throw unavailable();return id;}
 private OrderRef order(JsonNode j){return new OrderRef(id(j,"id","order_"),field(j,"receipt"),number(j,"amount"),field(j,"currency"),field(j,"status"));}
 private PaymentRef payment(JsonNode j){if(j==null||!j.path("captured").isBoolean())throw unavailable();return new PaymentRef(id(j,"id","pay_"),id(j,"order_id","order_"),number(j,"amount"),field(j,"currency"),field(j,"status"),j.path("captured").asBoolean(),number(j,"amount_refunded"));}
 private RefundRef refund(JsonNode j){return new RefundRef(id(j,"id","rfnd_"),id(j,"payment_id","pay_"),field(j,"receipt"),number(j,"amount"),field(j,"status"));}
 private <T> List<T> collect(String path,Function<JsonNode,T> convert){List<T> result=new ArrayList<>();for(int i=0;i<20;i++){var j=get(path+(path.contains("?")?"&":"?")+"count=100&skip="+(i*100));if(j==null||!j.path("items").isArray())throw unavailable();var items=j.path("items");for(var item:items)result.add(convert.apply(item));if(items.size()<100)return result;}throw unavailable();}
 private <T> Optional<T> unique(List<T> candidates){if(candidates.size()>1)throw unavailable();return candidates.stream().findFirst();}
 public OrderRef createOrder(long amount,String currency,String receipt){return order(post("/orders",Map.of("amount",amount,"currency",currency,"receipt",receipt)));}
 public Optional<OrderRef> findOrder(String receipt){return unique(collect("/orders?receipt="+receipt,this::order).stream().filter(r->receipt.equals(r.receipt())).toList());}
 public OrderRef fetchOrder(String id){return order(get("/orders/{id}",id));}
 public List<PaymentRef> payments(String orderId){var j=get("/orders/{id}/payments",orderId);if(j==null||!j.path("items").isArray())throw unavailable();List<PaymentRef> result=new ArrayList<>();for(var item:j.path("items"))result.add(payment(item));return result;}
 public PaymentRef fetchPayment(String id){return payment(get("/payments/{id}",id));}
 public RefundRef createRefund(String paymentId,long amount,String receipt){return refund(post("/payments/"+paymentId+"/refund",Map.of("amount",amount,"receipt",receipt)));}
 public Optional<RefundRef> findRefund(String paymentId,String receipt){
  var nodes=collect("/payments/"+paymentId+"/refunds",Function.identity());return unique(nodes.stream().filter(j->receipt.equals(j.path("receipt").asText())).map(this::refund).toList());
 }
 public RefundRef fetchRefund(String paymentId,String refundId){return refund(get("/payments/{p}/refunds/{r}",paymentId,refundId));}
 public boolean verifyCheckout(String order,String payment,String sig){return enabled&&verify((order+"|"+payment).getBytes(StandardCharsets.UTF_8),sig,keySecret);}
 public boolean verifyWebhook(byte[] body,String sig){return enabled&&verify(body,sig,webhookSecret);}
 public static boolean verify(byte[] body,String signature,String secret){
  if(signature==null||!signature.matches("[0-9a-fA-F]{64}")||secret==null||secret.isBlank())return false;
  try{var mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));return MessageDigest.isEqual(mac.doFinal(body),HexFormat.of().parseHex(signature));}catch(Exception e){return false;}
 }
}
