package com.lg.ecommerce.payment.integration;
import com.lg.ecommerce.payment.PaymentServiceApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest(classes=PaymentServiceApplication.class) @ActiveProfiles("test") @AutoConfigureMockMvc
class PaymentIntegrationTest extends AbstractPaymentCases{
 @Autowired MockMvc mvc;
 @Test void security()throws Exception{mvc.perform(get("/actuator/health")).andExpect(status().isOk());mvc.perform(get("/api/payments")).andExpect(status().isUnauthorized());mvc.perform(post("/api/payments/initiate")).andExpect(status().isUnauthorized());mvc.perform(post("/api/payments/webhooks/razorpay")).andExpect(status().isServiceUnavailable());mvc.perform(get("/api/payments/internal/anything")).andExpect(status().isUnauthorized());}
}
