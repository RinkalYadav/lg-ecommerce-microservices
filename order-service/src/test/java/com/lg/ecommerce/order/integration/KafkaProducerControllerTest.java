package com.lg.ecommerce.order.integration;

import com.lg.ecommerce.order.OrderServiceApplication;
import com.lg.ecommerce.order.kafka.KafkaProducerService;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.TimeoutException;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.concurrent.CompletableFuture;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(
        classes = {
                OrderServiceApplication.class,
                OrderTestSupport.TimeConfig.class
        },
        properties = {
                "order.kafka.dev.enabled=true",
                "order.kafka.dev.customer-id=10"
        }
)
@ActiveProfiles({"test", "dev"})
@AutoConfigureMockMvc
class KafkaProducerControllerTest
        extends OrderTestSupport {

    private static final String BASE =
            "/api/orders/dev/kafka";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private KafkaProducerService producer;

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry registry) {

        h2(registry, "kafka_controller_test");
    }

    private MockHttpServletRequestBuilder request(
            String endpoint,
            String body) {

        return post(BASE + endpoint)
                .contentType("application/json")
                .content(body);
    }

    private MockHttpServletRequestBuilder authorized(
            String endpoint,
            String body) {

        return request(endpoint, body)
                .header(
                        "Authorization",
                        "Bearer " + customer.bearerToken()
                );
    }

    private SendResult<String, String> success() {

        var record = new ProducerRecord<>(
                KafkaProducerService.TOPIC,
                "order-101",
                "Hello"
        );

        var metadata = new RecordMetadata(
                new TopicPartition(
                        KafkaProducerService.TOPIC,
                        1
                ),
                0L,
                0,
                0L,
                -1,
                -1
        );

        return new SendResult<>(record, metadata);
    }

    @Test
    void authenticatedPublishingSuccess() throws Exception {

        when(producer.publish("order-101", "Hello"))
                .thenReturn(
                        CompletableFuture.completedFuture(
                                success()
                        )
                );

        var result = mvc.perform(
                        authorized(
                                "/publish",
                                """
                                {
                                  "key":"order-101",
                                  "message":"Hello"
                                }
                                """
                        )
                ).andExpect(
                        org.springframework.test.web.servlet.result
                                .MockMvcResultMatchers.request().asyncStarted()
                )
                .andReturn();

        mvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.status").value("PUBLISHED")
                )
                .andExpect(
                        jsonPath("$.topic")
                                .value(KafkaProducerService.TOPIC)
                )
                .andExpect(jsonPath("$.partition").value(1))
                .andExpect(jsonPath("$.offset").value(0));

        verify(producer).publish("order-101", "Hello");
    }

    @Test
    void authenticatedJsonPublishing() throws Exception {

        when(producer.publishJson("order-101", "Hello"))
                .thenReturn(
                        CompletableFuture.completedFuture(
                                success()
                        )
                );

        var result = mvc.perform(
                        authorized(
                                "/publish-json",
                                """
                                {
                                  "key":"order-101",
                                  "message":"Hello"
                                }
                                """
                        )
                ).andExpect(
                        org.springframework.test.web.servlet.result
                                .MockMvcResultMatchers.request().asyncStarted()
                )
                .andReturn();

        mvc.perform(asyncDispatch(result))
                .andExpect(status().isOk());

        verify(producer).publishJson("order-101", "Hello");
    }

    @Test
    void missingJwtRejected() throws Exception {

        mvc.perform(
                request(
                        "/publish",
                        """
                        {"message":"Hello"}
                        """
                )
        ).andExpect(status().isUnauthorized());

        verifyNoInteractions(producer);
    }

    @Test
    void invalidJwtRejected() throws Exception {

        mvc.perform(
                request(
                        "/publish",
                        """
                        {"message":"Hello"}
                        """
                ).header(
                        "Authorization",
                        "Bearer invalid-token"
                )
        ).andExpect(status().isUnauthorized());

        verifyNoInteractions(producer);
    }

    @Test
    void sellerRejected() throws Exception {

        var seller = principal(
                11,
                "seller@example.test",
                "SELLER"
        );

        mvc.perform(
                request(
                        "/publish",
                        """
                        {"message":"Hello"}
                        """
                ).header(
                        "Authorization",
                        "Bearer " + seller.bearerToken()
                )
        ).andExpect(status().isForbidden());

        verifyNoInteractions(producer);
    }

    @Test
    void unauthorizedCustomerRejected() throws Exception {

        var other = principal(
                11,
                "another@example.test",
                "CUSTOMER"
        );

        mvc.perform(
                request(
                        "/publish",
                        """
                        {"message":"Hello"}
                        """
                ).header(
                        "Authorization",
                        "Bearer " + other.bearerToken()
                )
        ).andExpect(status().isForbidden());

        verifyNoInteractions(producer);
    }

    @Test
    void nonLocalRequestRejected() throws Exception {

        mvc.perform(
                authorized(
                        "/publish",
                        """
                        {"message":"Hello"}
                        """
                ).with(servletRequest -> {

                    servletRequest.setRemoteAddr(
                            "192.0.2.10"
                    );

                    return servletRequest;
                })
        ).andExpect(status().isForbidden());

        verifyNoInteractions(producer);
    }

    @Test
    void invalidMessageRejected() throws Exception {

        mvc.perform(
                authorized(
                        "/publish",
                        """
                        {"message":""}
                        """
                )
        ).andExpect(status().isBadRequest());

        verifyNoInteractions(producer);
    }

    @Test
    void oversizedMessageRejected() throws Exception {

        String body = JSON.writeValueAsString(
                java.util.Map.of(
                        "message",
                        "x".repeat(1001)
                )
        );

        mvc.perform(
                authorized("/publish", body)
        ).andExpect(status().isBadRequest());

        verifyNoInteractions(producer);
    }

    @Test
    void brokerFailureReturns503() throws Exception {

        when(producer.publish(isNull(), eq("Hello")))
                .thenReturn(
                        CompletableFuture.failedFuture(
                                new TimeoutException(
                                        "Broker unavailable"
                                )
                        )
                );

        var result = mvc.perform(
                        authorized(
                                "/publish",
                                """
                                {"message":"Hello"}
                                """
                        )
                ).andExpect(
                        org.springframework.test.web.servlet.result
                                .MockMvcResultMatchers.request().asyncStarted()
                )
                .andReturn();

        mvc.perform(asyncDispatch(result))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }
}