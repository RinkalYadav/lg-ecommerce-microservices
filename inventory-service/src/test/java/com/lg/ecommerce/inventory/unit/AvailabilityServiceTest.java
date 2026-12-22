package com.lg.ecommerce.inventory.unit;

import com.lg.ecommerce.inventory.client.ProductClient;
import com.lg.ecommerce.inventory.dto.request.*;
import com.lg.ecommerce.inventory.entity.Inventory;
import com.lg.ecommerce.inventory.exception.InventoryException;
import com.lg.ecommerce.inventory.repository.*;
import com.lg.ecommerce.inventory.service.InventoryService;
import com.lg.ecommerce.inventory.service.impl.InventoryTransactions;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class AvailabilityServiceTest {
    @Test void batchUsesSingleInventoryQueryAndRespectsQuantity(){
        InventoryRepository rows=mock(InventoryRepository.class);ProductClient catalog=mock(ProductClient.class);
        var service=new InventoryService(mock(InventoryTransactions.class),rows,mock(StockReservationRepository.class),
            mock(StockMovementRepository.class),catalog,mock(ObjectMapper.class),new SimpleMeterRegistry());
        var i=new Inventory(1,10,4,LocalDateTime.now());i.change(4,2,LocalDateTime.now());
        when(rows.findByProductIdIn(anyCollection())).thenReturn(List.of(i));
        var response=service.batch(new BatchRequest(List.of(new AvailabilityItem(1L,2),new AvailabilityItem(2L,1))));
        assertFalse(response.allAvailable());assertTrue(response.items().get(0).available());assertEquals("NOT_INITIALIZED",response.items().get(1).availabilityStatus());
        verify(rows,times(1)).findByProductIdIn(anyCollection());verify(catalog).visible(1);verify(catalog).visible(2);
    }
    @Test void duplicateBatchRejectedBeforeRemoteCalls(){
        InventoryRepository rows=mock(InventoryRepository.class);ProductClient catalog=mock(ProductClient.class);
        var service=new InventoryService(mock(InventoryTransactions.class),rows,mock(StockReservationRepository.class),
            mock(StockMovementRepository.class),catalog,mock(ObjectMapper.class),new SimpleMeterRegistry());
        assertEquals(400,assertThrows(InventoryException.class,()->service.batch(new BatchRequest(List.of(new AvailabilityItem(1L,2),new AvailabilityItem(1L,1))))).status());
        verifyNoInteractions(rows,catalog);
    }
}
