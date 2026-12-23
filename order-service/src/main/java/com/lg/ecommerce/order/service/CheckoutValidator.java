package com.lg.ecommerce.order.service;
import com.lg.ecommerce.order.client.*;
import com.lg.ecommerce.order.config.OrderSettings;
import com.lg.ecommerce.order.dto.CheckoutRequest;
import com.lg.ecommerce.order.exception.OrderException;
import com.lg.ecommerce.order.security.CustomerPrincipal;
import java.math.*;
import java.util.*;
import org.springframework.stereotype.Component;
import io.micrometer.core.instrument.MeterRegistry;
@Component
public class CheckoutValidator {
 private final CartClient cart;private final ProductClient products;private final InventoryClient inventory;private final OrderSettings settings;private final MeterRegistry meters;
 public CheckoutValidator(CartClient cart,ProductClient products,InventoryClient inventory,OrderSettings settings,MeterRegistry meters){this.cart=cart;this.products=products;this.inventory=inventory;this.settings=settings;this.meters=meters;}
 public CheckoutSnapshot prepare(CustomerPrincipal customer,CheckoutRequest request){
  if(!settings.currency().equals(request.currency()))throw OrderException.bad("Unsupported currency");
  var c=cart.get(customer.bearerToken());
  if(c.items().isEmpty())throw OrderException.conflict("Cart is empty");
  if(c.cartId()==null||c.cartId()<1||c.cartVersion()==null||!c.cartVersion().equals(request.expectedCartVersion()))throw OrderException.conflict("Cart changed; refresh cart");
  if(c.items().size()>settings.maxItems()||c.items().size()!=c.distinctItemCount())throw OrderException.conflict("Invalid cart size");
  if(!Boolean.TRUE.equals(c.pricingComplete())||!Boolean.TRUE.equals(c.availabilityComplete()))throw OrderException.unavailable("Cart price or stock verification incomplete");
  if(!Boolean.TRUE.equals(c.allItemsAvailable()))throw OrderException.conflict("Cart contains unavailable items");
  if(!settings.currency().equals(c.currency()))throw OrderException.conflict("Unsupported cart currency");
  var expected=new TreeMap<Long,Integer>();var lines=new ArrayList<CheckoutSnapshot.Line>();BigDecimal total=BigDecimal.ZERO.setScale(2);long qty=0;
  for(var item:c.items()){
   if(item==null||item.productId()==null||item.productId()<1||item.quantity()==null||item.quantity()<1||item.quantity()>settings.maxItemQuantity()||expected.put(item.productId(),item.quantity())!=null)throw OrderException.conflict("Invalid cart item");
   qty+=item.quantity();if(qty>settings.maxTotalQuantity())throw OrderException.conflict("Cart quantity exceeds limit");
   var p=products.lookup(item.productId()).orElseThrow(()->OrderException.conflict("Product unavailable"));
   if(!p.supports(settings.currency()))throw OrderException.conflict("Unsupported product currency");
   if(item.currentUnitPrice()==null||p.price().compareTo(item.currentUnitPrice())!=0||!settings.currency().equals(item.currency()))priceConflict();
   lines.add(new CheckoutSnapshot.Line(p.id(),p.sellerId(),p.name(),p.sku(),item.quantity(),p.price()));
   total=total.add(p.price().multiply(BigDecimal.valueOf(item.quantity())));
  }
  if(qty!=c.totalQuantity()||c.totalAmount()==null||total.compareTo(c.totalAmount())!=0||total.compareTo(request.expectedTotalAmount())!=0)priceConflict();
  inventory.availability(expected.entrySet().stream().map(e->new InventoryClient.Requested(e.getKey(),e.getValue())).toList(),customer.bearerToken());
  // Last remote snapshot/version check is the acceptance boundary; no cross-service DB lock.
  var v=cart.validate(customer.bearerToken());
  if(!Objects.equals(c.cartVersion(),v.cartVersion()))throw OrderException.conflict("Cart changed; refresh cart");
  if(!v.pricingComplete()||!v.availabilityComplete())throw OrderException.unavailable("Cart verification incomplete");
  if(!v.valid()||!v.allItemsAvailable())throw OrderException.conflict("Cart is not available");
  Map<Long,Integer> check=new TreeMap<>();
  for(var i:v.items())if(i==null||i.productId()==null||!Boolean.TRUE.equals(i.available())||i.requestedQuantity()==null||check.put(i.productId(),i.requestedQuantity())!=null)throw OrderException.conflict("Cart validation mismatch");
  if(!check.equals(expected))throw OrderException.conflict("Cart changed; refresh cart");
  // Re-read current priced Cart at the validation boundary to catch prices/version changed during downstream checks.
  var last=cart.get(customer.bearerToken());
  if(!Objects.equals(last.cartId(),c.cartId())||!Objects.equals(last.cartVersion(),c.cartVersion()))throw OrderException.conflict("Cart changed; refresh cart");
  if(!last.pricingComplete()||!last.availabilityComplete())throw OrderException.unavailable("Cart verification incomplete");
  if(!last.allItemsAvailable()||last.items().size()!=lines.size()||last.distinctItemCount()!=lines.size()||last.totalQuantity()!=qty||!settings.currency().equals(last.currency()))throw OrderException.conflict("Cart unavailable");
  var byProduct=new HashMap<Long,CheckoutSnapshot.Line>();lines.forEach(l->byProduct.put(l.productId(),l));
  for(var i:last.items()){if(i==null||i.productId()==null)throw OrderException.unavailable("Cart response invalid");var l=byProduct.remove(i.productId());if(l==null||!Objects.equals(i.quantity(),l.quantity())||i.currentUnitPrice()==null||l.price().compareTo(i.currentUnitPrice())!=0||!settings.currency().equals(i.currency()))priceConflict();}
  if(!byProduct.isEmpty()||last.totalAmount()==null||last.totalAmount().compareTo(total)!=0)priceConflict();
  lines.sort(Comparator.comparingLong(CheckoutSnapshot.Line::productId));
  return new CheckoutSnapshot(c.cartId(),c.cartVersion(),List.copyOf(lines),total,settings.currency(),request.shippingAddress().normalized());
 }
 private void priceConflict(){meters.counter("order.price.conflicts").increment();throw OrderException.conflict("Cart price changed; refresh cart and confirm current total");}
}
