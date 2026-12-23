package com.lg.ecommerce.order.service;
import java.util.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import com.lg.ecommerce.order.dto.CheckoutRequest;
import com.lg.ecommerce.order.exception.OrderException;
import tools.jackson.databind.ObjectMapper;
public final class OrderKeys {
 private OrderKeys(){}
 public static String number(Instant now){return "LG-"+DateTimeFormatter.BASIC_ISO_DATE.format(now.atOffset(ZoneOffset.UTC).toLocalDate())+"-"+UUID.randomUUID().toString().toUpperCase(Locale.ROOT);}
 public static String hash(String s){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 public static String keyHash(String key){if(key==null||!key.matches("[A-Za-z0-9._:-]{1,128}"))throw OrderException.bad("Invalid Idempotency-Key");return hash(key);}
 public static String fingerprint(CheckoutRequest r,ObjectMapper json){return hash(json.writeValueAsString(List.of(r.expectedCartVersion(),r.expectedTotalAmount().setScale(2).toPlainString(),r.currency(),r.shippingAddress().normalized())));}
 public static String reference(String number,long product){return number+"-"+product;}
 public static String reserveKey(String reference){return "reserve:"+hash(reference);}
 public static String releaseKey(String reference){return "release:"+hash(reference);}
 public static String confirmKey(String reference){return "confirm:"+hash(reference);}
 public static void checkNumber(String n){if(n==null||!n.matches("LG-[0-9]{8}-[0-9A-F]{8}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{12}"))throw OrderException.bad("Invalid order number");}
}
