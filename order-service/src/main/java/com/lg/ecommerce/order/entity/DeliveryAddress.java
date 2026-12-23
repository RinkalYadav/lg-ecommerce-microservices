package com.lg.ecommerce.order.entity;
import jakarta.persistence.*;
import com.lg.ecommerce.order.dto.AddressRequest;
@Embeddable
public class DeliveryAddress {
 @Column(nullable=false,length=100,updatable=false) private String recipientName;
 @Column(nullable=false,length=20,updatable=false) private String phoneNumber;
 @Column(nullable=false,length=200,updatable=false) private String addressLine1;
 @Column(length=200,updatable=false) private String addressLine2;
 @Column(nullable=false,length=100,updatable=false) private String city;
 @Column(nullable=false,length=100,updatable=false) private String state;
 @Column(nullable=false,length=16,updatable=false) private String postalCode;
 @Column(nullable=false,length=80,updatable=false) private String country;
 protected DeliveryAddress(){}
 public DeliveryAddress(AddressRequest r){recipientName=r.recipientName();phoneNumber=r.phoneNumber();addressLine1=r.addressLine1();addressLine2=r.addressLine2();city=r.city();state=r.state();postalCode=r.postalCode();country=r.country();}
 public AddressRequest dto(){return new AddressRequest(recipientName,phoneNumber,addressLine1,addressLine2,city,state,postalCode,country);}
}
