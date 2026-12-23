package com.lg.ecommerce.order.dto;
import jakarta.validation.constraints.*;
public record AddressRequest(@NotBlank @Size(max=100) String recipientName,
 @NotBlank @Pattern(regexp="[0-9+][0-9 -]{6,19}") String phoneNumber,
 @NotBlank @Size(max=200) String addressLine1,@Size(max=200) String addressLine2,
 @NotBlank @Size(max=100) String city,@NotBlank @Size(max=100) String state,
 @NotBlank @Pattern(regexp="[A-Za-z0-9 -]{3,16}") String postalCode,
 @NotBlank @Size(max=80) String country){
 public AddressRequest normalized(){return new AddressRequest(recipientName.strip(),phoneNumber.strip(),addressLine1.strip(),addressLine2==null?null:addressLine2.strip(),city.strip(),state.strip(),postalCode.strip(),country.strip());}
}
