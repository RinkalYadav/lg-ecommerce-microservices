package com.lg.ecommerce.cart.service;

import com.lg.ecommerce.cart.enums.OperationType;
import com.lg.ecommerce.cart.exception.CartException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
public record OperationKey(long customerId,OperationType type,String hash,String fingerprint){
    public static OperationKey of(long customer,OperationType type,String key,String request){
        if(key==null||!key.matches("[A-Za-z0-9._:-]{1,128}"))throw CartException.bad("Invalid Idempotency-Key");
        return new OperationKey(customer,type,digest(key),digest(request));
    }
    private static String digest(String s){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}
      catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
}
