package com.lg.ecommerce.inventory.integration;

import com.lg.ecommerce.inventory.dto.request.*;
import com.lg.ecommerce.inventory.enums.*;
import com.lg.ecommerce.inventory.service.OperationReply;
import org.junit.jupiter.api.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

abstract class AbstractConcurrencyCases extends InventoryTestSupport{
    List<Integer> parallel(List<Callable<Integer>> calls)throws Exception{
        ExecutorService pool=Executors.newFixedThreadPool(calls.size());
        CountDownLatch ready=new CountDownLatch(calls.size()),start=new CountDownLatch(1);
        try{
            List<Future<Integer>> futures=new ArrayList<>();
            for(var c:calls)futures.add(pool.submit(()->{ready.countDown();if(!start.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Start timeout");return c.call();}));
            assertTrue(ready.await(10,TimeUnit.SECONDS));start.countDown();
            var result=new ArrayList<Integer>();for(var f:futures)result.add(f.get(60,TimeUnit.SECONDS));return result;
        }finally{start.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(10,TimeUnit.SECONDS));}
    }
    @Test void twentyCompetingReservations()throws Exception{
        init(10);List<Callable<Integer>> requests=new ArrayList<>();
        for(int n=0;n<20;n++){int x=n;requests.add(()->callStatus(()->inventory.reserve(new ReserveRequest(101L,1,"ref-"+x,25L),"k-"+x,ORDER)));}
        var results=parallel(requests);assertEquals(10,Collections.frequency(results,201));assertEquals(10,Collections.frequency(results,409));
        stock(10,10);assertEquals(10,reservations.count());assertEquals(10,movement(StockMovementType.STOCK_RESERVED));
    }
    @Test void duplicateConfirm()throws Exception{
        init(10);UUID id=reserve(5,"order","reserve");
        List<Callable<Integer>> requests=new ArrayList<>();for(int n=0;n<6;n++){int x=n;requests.add(()->callStatus(()->inventory.transition(id,true,"confirm-"+x,ORDER)));}
        assertTrue(parallel(requests).stream().allMatch(i->i==200));stock(5,0);assertEquals(1,movement(StockMovementType.STOCK_DEDUCTED));assertEquals(ReservationStatus.CONFIRMED,inventory.reservation(id,ORDER).status());
    }
    @Test void confirmVsRelease()throws Exception{
        init(10);UUID id=reserve(4,"ref","reserve");
        var results=parallel(List.of(()->callStatus(()->inventory.transition(id,true,"confirm",ORDER)),()->callStatus(()->inventory.transition(id,false,"release",ORDER))));
        assertEquals(1,Collections.frequency(results,200));assertEquals(1,Collections.frequency(results,409));
        var state=inventory.reservation(id,ORDER).status();assertTrue(Set.of(ReservationStatus.CONFIRMED,ReservationStatus.RELEASED).contains(state));
        stock(state==ReservationStatus.CONFIRMED?6:10,0);assertEquals(1,movement(StockMovementType.STOCK_DEDUCTED)+movement(StockMovementType.RESERVATION_RELEASED));
    }
    @Test void confirmVsExpiration()throws Exception{
        init(10);UUID id=reserve(4,"ref","reserve");clock.advance(Duration.ofMinutes(15));
        var results=parallel(List.of(()->callStatus(()->inventory.transition(id,true,"confirm",ORDER)),()->tx.expire(id)?200:204));
        assertEquals(409,results.get(0));stock(10,0);assertEquals(ReservationStatus.EXPIRED,inventory.reservation(id,ORDER).status());
        assertEquals(1,movement(StockMovementType.RESERVATION_EXPIRED));assertEquals(0,movement(StockMovementType.STOCK_DEDUCTED));
    }
    @Test void removeVsReserve()throws Exception{
        init(10);var results=parallel(List.of(()->callStatus(()->inventory.adjust(101,new AdjustmentRequest(7,"damage"),false,"remove",SELLER)),
            ()->callStatus(()->inventory.reserve(new ReserveRequest(101L,7,"ref",25L),"reserve",ORDER))));
        assertEquals(1,Collections.frequency(results,409));assertTrue(results.contains(200)||results.contains(201));
        if(results.get(0)==200)stock(3,0);else stock(10,7);
        assertEquals(1,movement(StockMovementType.STOCK_REMOVED)+movement(StockMovementType.STOCK_RESERVED));
    }
    @Test void concurrentInitialization()throws Exception{
        var result=parallel(List.of(()->callStatus(()->inventory.initialize(new InitializeRequest(101L,10),"init-a",SELLER)),
            ()->callStatus(()->inventory.initialize(new InitializeRequest(101L,10),"init-b",SELLER))));
        assertEquals(1,Collections.frequency(result,201));assertEquals(1,Collections.frequency(result,409));assertEquals(1,inventories.count());assertEquals(1,movement(StockMovementType.INITIAL_STOCK));stock(10,0);
    }
    @Test void identicalAdjustments()throws Exception{
        init(10);var addition=new AdjustmentRequest(5,"shipment");
        List<Callable<Integer>> calls=new ArrayList<>();for(int i=0;i<8;i++)calls.add(()->callStatus(()->inventory.adjust(101,addition,true,"same-key",SELLER)));
        assertTrue(parallel(calls).stream().allMatch(s->s==200));stock(15,0);assertEquals(1,movement(StockMovementType.STOCK_ADDED));
    }
    @Test void competingExpiryWorkers()throws Exception{
        init(10);UUID id=reserve(6,"ref","reserve");clock.advance(Duration.ofMinutes(16));
        List<Callable<Integer>> calls=new ArrayList<>();for(int i=0;i<6;i++)calls.add(()->tx.expire(id)?200:204);
        assertEquals(1,Collections.frequency(parallel(calls),200));stock(10,0);assertEquals(1,movement(StockMovementType.RESERVATION_EXPIRED));assertEquals(ReservationStatus.EXPIRED,inventory.reservation(id,ORDER).status());
    }
    @Test void concurrentReserveAndAbortSameKey()throws Exception{
        init(10);var request=new com.lg.ecommerce.inventory.dto.request.ReserveRequest(101L,2,"race-abort",25L);
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        var ready=new java.util.concurrent.CountDownLatch(2);var go=new java.util.concurrent.CountDownLatch(1);
        try{
            var a=pool.submit(()->{ready.countDown();go.await();return inventory.reserve(request,"race-abort",ORDER);});
            var b=pool.submit(()->{ready.countDown();go.await();return inventory.abortReservation(request,"race-abort",ORDER);});
            assertTrue(ready.await(5,java.util.concurrent.TimeUnit.SECONDS));go.countDown();
            var ra=a.get(20,java.util.concurrent.TimeUnit.SECONDS);var rb=b.get(20,java.util.concurrent.TimeUnit.SECONDS);
            assertEquals(ra,rb);assertTrue(ra.status()==201||ra.status()==409);
            stock(10,ra.status()==201?2:0);assertEquals(ra.status()==201?1:0,reservations.count());
        }finally{go.countDown();pool.shutdownNow();}
    }
}
