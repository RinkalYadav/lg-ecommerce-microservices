package com.lg.ecommerce.inventory.unit;

import com.lg.ecommerce.inventory.entity.*;
import com.lg.ecommerce.inventory.enums.*;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import static org.junit.jupiter.api.Assertions.*;
class InventoryEntityTest {
    @Test void derivedAvailability(){var i=new Inventory(1,2,10,LocalDateTime.now());i.change(10,4,LocalDateTime.now());assertEquals(6,i.getAvailableQuantity());}
    @Test void invalidInvariant(){var i=new Inventory(1,2,10,LocalDateTime.now());assertThrows(IllegalArgumentException.class,()->i.change(2,3,LocalDateTime.now()));assertThrows(IllegalArgumentException.class,()->i.change(-1,0,LocalDateTime.now()));}
    @Test void terminalReservationCannotTransition(){var now=LocalDateTime.now();var i=new Inventory(1,2,10,now);var r=new StockReservation(i,"ref",5,"order-service",2,now,now.plusMinutes(15));r.transition(ReservationStatus.CONFIRMED,now);assertThrows(IllegalStateException.class,()->r.transition(ReservationStatus.RELEASED,now));}
}
