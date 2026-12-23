package com.lg.ecommerce.payment.provider;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import static org.junit.jupiter.api.Assertions.*;
class RazorpayHttpTest{
 @Test void orderCreationAndFetch()throws Exception{
  var server=HttpServer.create(new InetSocketAddress("localhost",0),0);var posts=new AtomicInteger();
  server.createContext("/orders",e->{try{
   if("POST".equals(e.getRequestMethod())){posts.incrementAndGet();String body=new String(e.getRequestBody().readAllBytes(),StandardCharsets.UTF_8);if(!body.contains("10000")||!body.contains("PAY-TEST")){e.sendResponseHeaders(400,-1);return;}}
   String json="{\"id\":\"order_mock\",\"receipt\":\"PAY-TEST\",\"amount\":10000,\"currency\":\"INR\",\"status\":\"created\"}";
   byte[] bytes=json.getBytes(StandardCharsets.UTF_8);e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(200,bytes.length);e.getResponseBody().write(bytes);
  }finally{e.close();}});
  server.start();try{var client=RestClient.builder().baseUrl("http://localhost:"+server.getAddress().getPort()).build();var gateway=new RazorpayPaymentGateway(client,"rzp_test_fake","fake-secret","fake-webhook");assertEquals("order_mock",gateway.createOrder(10000,"INR","PAY-TEST").id());assertEquals(10000,gateway.fetchOrder("order_mock").amount());assertEquals(1,posts.get());}finally{server.stop(0);}
 }
}
