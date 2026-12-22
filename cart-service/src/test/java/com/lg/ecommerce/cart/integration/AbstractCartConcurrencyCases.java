package com.lg.ecommerce.cart.integration;

import com.lg.ecommerce.cart.dto.request.*;
import com.lg.ecommerce.cart.exception.CartException;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
abstract class AbstractCartConcurrencyCases extends CartTestSupport {
    List<Integer> concurrent(List<Callable<Integer>> work)throws Exception{
        ExecutorService pool=Executors.newFixedThreadPool(work.size());CountDownLatch ready=new CountDownLatch(work.size()),go=new CountDownLatch(1);
        try{List<Future<Integer>> futures=new ArrayList<>();
            for(var c:work)futures.add(pool.submit(()->{ready.countDown();if(!go.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Barrier timeout");return c.call();}));
            assertTrue(ready.await(10,TimeUnit.SECONDS));go.countDown();var result=new ArrayList<Integer>();for(var f:futures)result.add(f.get(60,TimeUnit.SECONDS));return result;
        }finally{go.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(10,TimeUnit.SECONDS));}
    }
    private int successes(List<Integer> results){
        assertTrue(results.stream().allMatch(s->s==200||s==201||s==409),"Unexpected statuses: "+results);
        return Collections.frequency(results,200)+Collections.frequency(results,201);
    }
    @Test void concurrentFirstCart()throws Exception{
        var result=concurrent(List.of(()->callStatus(()->add(101,1,"first-a")),()->callStatus(()->add(102,1,"first-b"))));
        int successes=successes(result);assertTrue(successes>=1);assertEquals(1,carts.count());assertEquals(successes,items.count());assertEquals(successes,reader.snapshot(customer.id()).totalQuantity());
    }
    @Test void concurrentIncrements()throws Exception{
        add(101,1,"first");List<Callable<Integer>> calls=new ArrayList<>();
        for(int n=0;n<10;n++){int i=n;calls.add(()->callStatus(()->add(101,1,"increment-"+i)));}
        var results=concurrent(calls);int successes=successes(results);assertTrue(successes>=1);assertEquals(1+successes,quantity(101));assertEquals(1,items.count());assertEquals(1,carts.count());assertEquals(1+successes,operations.count());
    }
    @Test void concurrentSameProduct()throws Exception{
        var result=concurrent(List.of(()->callStatus(()->add(101,1,"a")),()->callStatus(()->add(101,1,"b"))));
        assertEquals(successes(result),quantity(101));assertEquals(1,items.count());assertEquals(1,carts.count());
    }
    @Test void concurrentIdempotentAdd()throws Exception{
        List<Callable<Integer>> calls=new ArrayList<>();for(int n=0;n<6;n++)calls.add(()->callStatus(()->add(101,2,"same")));
        var result=concurrent(calls);assertTrue(result.stream().allMatch(s->s==201),"Expected exact replay: "+result);
        assertEquals(2,quantity(101));assertEquals(1,operations.count());var replay=add(101,2,"same");assertTrue(replay.json().length()>255);assertEquals(201,replay.status());
    }
    @Test void staleAbsoluteUpdate()throws Exception{
        add(101,1,"first");long version=reader.snapshot(customer.id()).version(),itemId=item(101).itemId();
        var result=concurrent(List.of(()->callStatus(()->service.update(customer,itemId,new UpdateQuantityRequest(2),"update-a",version)),
            ()->callStatus(()->service.update(customer,itemId,new UpdateQuantityRequest(3),"update-b",version))));
        assertEquals(1,Collections.frequency(result,200));assertEquals(1,Collections.frequency(result,409));assertTrue(Set.of(2,3).contains(quantity(101)));assertEquals(1,items.count());
    }
    @Test void addVsRemove()throws Exception{
        add(101,1,"first");long id=item(101).itemId();
        var result=concurrent(List.of(()->callStatus(()->add(101,1,"add")),()->{service.remove(customer,id);return 204;}));
        assertEquals(204,result.get(1));assertTrue(Set.of(200,201,409).contains(result.get(0)));
        assertTrue(Set.of(0,1).contains(quantity(101)));assertEquals(quantity(101)==0?0:1,items.count());assertEquals(1,carts.count());
    }
    @Test void clearVsAdd()throws Exception{
        add(101,1,"first");add(102,1,"second");
        var result=concurrent(List.of(()->{service.clear(customer);return 204;},()->callStatus(()->add(103,1,"third"))));
        assertEquals(204,result.get(0));assertTrue(Set.of(201,409).contains(result.get(1)));
        assertEquals(0,quantity(101));assertEquals(0,quantity(102));assertTrue(Set.of(0,1).contains(quantity(103)));assertEquals(quantity(103)==0?0:1,items.count());assertEquals(1,carts.count());
    }
    @Test void concurrentLimits()throws Exception{
        add(101,11,"first");var result=concurrent(List.of(()->callStatus(()->add(102,1,"a")),()->callStatus(()->add(103,1,"b"))));
        assertEquals(1,Collections.frequency(result,201));assertEquals(1,Collections.frequency(result,409));
        assertEquals(12,reader.snapshot(customer.id()).totalQuantity());assertEquals(2,items.count());
    }
}
