package com.lg.ecommerce.payment.controller;
import com.lg.ecommerce.payment.exception.PaymentException;
import com.lg.ecommerce.payment.provider.PaymentGateway;
import com.lg.ecommerce.payment.service.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.*;
import java.io.IOException;
import java.util.*;
@RestController @RequestMapping("/api/payments/webhooks")
public class WebhookController{
 private final PaymentGateway gateway;private final PaymentTx tx;private final ObjectMapper mapper;private final io.micrometer.core.instrument.MeterRegistry meters;
 public WebhookController(PaymentGateway g,PaymentTx t,ObjectMapper m,io.micrometer.core.instrument.MeterRegistry meters){gateway=g;tx=t;mapper=m;this.meters=meters;}
 private String single(HttpServletRequest r,String name,boolean required){var values=Collections.list(r.getHeaders(name));if(values.size()>1||(required&&values.isEmpty()))throw PaymentException.bad("Invalid webhook headers");return values.isEmpty()?null:values.get(0);}
 private String id(JsonNode j,String key,String prefix){var v=j.path(key);if(v.isMissingNode()||v.isNull())return null;String s=v.asText();if(!PaymentRules.providerId(s,prefix))throw PaymentException.bad("Invalid webhook entity reference");return s;}
 @PostMapping("/razorpay") public Map<String,String> accept(HttpServletRequest req)throws IOException{
  if(!gateway.enabled())throw PaymentException.unavailable("Razorpay sandbox not enabled");
  var bytes=req.getInputStream().readNBytes(262145);if(bytes.length>262144)throw new PaymentException(413,"Webhook too large");
  if(!gateway.verifyWebhook(bytes,single(req,"X-Razorpay-Signature",true))){meters.counter("payment.signature.rejected","type","webhook").increment();throw new PaymentException(401,"Invalid webhook signature");}
  JsonNode j;try{j=mapper.readTree(bytes);}catch(Exception e){throw PaymentException.bad("Malformed webhook");}
  if(j==null||!j.isObject())throw PaymentException.bad("Malformed webhook");
  String type=j.path("event").asText();if(!type.matches("[a-zA-Z0-9_.]{1,64}"))throw PaymentException.bad("Invalid webhook event");
  var payload=j.path("payload");var p=payload.path("payment").path("entity");var o=payload.path("order").path("entity");var r=payload.path("refund").path("entity");
  String order=id(p,"order_id","order_");if(order==null)order=id(o,"id","order_");String payment=id(p,"id","pay_");if(payment==null)payment=id(r,"payment_id","pay_");String refund=id(r,"id","rfnd_");
  String hash=PaymentRules.hash(bytes);String event=single(req,"X-Razorpay-Event-Id",false);if(event==null)event="hash:"+hash;if(!event.matches("[A-Za-z0-9_.:-]{1,128}"))throw PaymentException.bad("Invalid webhook event ID");
  try{tx.event(event,type,hash,order,payment,refund);}catch(DataIntegrityViolationException e){tx.event(event,type,hash,order,payment,refund);}
  // Durable receipt before ACK; scheduler performs authoritative verification.
  return Map.of("status","accepted");
 }
}
