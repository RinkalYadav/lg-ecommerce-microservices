package com.lg.ecommerce.payment.service;
import com.lg.ecommerce.payment.exception.PaymentException;
import java.math.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
public final class PaymentRules {
 private PaymentRules(){}
 public static long minor(BigDecimal v,String currency){
  if(v==null||v.signum()<=0||v.scale()>2||!"INR".equals(currency))throw PaymentException.bad("Invalid amount or currency");
  try{return v.movePointRight(2).longValueExact();}catch(ArithmeticException e){throw PaymentException.bad("Amount exceeds supported precision");}
 }
 public static BigDecimal major(long v){return BigDecimal.valueOf(v,2);}
 public static String number(String prefix){return prefix+"-"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT);}
 public static String hash(String s){return hash(s.getBytes(StandardCharsets.UTF_8));}
 public static String hash(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(Exception e){throw new IllegalStateException(e);}}
 public static String key(String k){if(k==null||!k.matches("[A-Za-z0-9._:-]{1,128}"))throw PaymentException.bad("Invalid Idempotency-Key");return hash(k);}
 public static void order(String n){if(n==null||!n.matches("LG-[0-9]{8}-[0-9A-F]{8}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{12}"))throw PaymentException.bad("Invalid order number");}
 public static void payment(String n){if(n==null||!n.matches("PAY-[A-F0-9]{32}"))throw PaymentException.bad("Invalid payment number");}
 public static void refund(String n){if(n==null||!n.matches("REF-[A-F0-9]{32}"))throw PaymentException.bad("Invalid refund number");}
 public static boolean providerId(String n,String prefix){return n!=null&&n.matches(prefix+"[A-Za-z0-9]{1,80}");}
}
