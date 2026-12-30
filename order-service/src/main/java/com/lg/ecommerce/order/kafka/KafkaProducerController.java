package com.lg.ecommerce.order.kafka;

import com.lg.ecommerce.order.exception.OrderException;
import com.lg.ecommerce.order.kafka.dto.KafkaPublishRequest;
import com.lg.ecommerce.order.kafka.dto.KafkaPublishResponse;
import com.lg.ecommerce.order.security.Customers;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.support.SendResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.DeferredResult;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

@RestController
@RequestMapping("/api/orders/dev/kafka")
@Profile("dev")
@ConditionalOnProperty(
        name = "order.kafka.dev.enabled",
        havingValue = "true"
)
public class KafkaProducerController {

    private final KafkaProducerService producer;

    private final long allowedCustomerId;

    public KafkaProducerController(
            KafkaProducerService producer,
            @Value("${order.kafka.dev.customer-id:0}")
            long allowedCustomerId) {

        this.producer = producer;
        this.allowedCustomerId = allowedCustomerId;
    }

    @PostMapping("/publish")
    public DeferredResult<ResponseEntity<?>> publish(
            @Valid @RequestBody KafkaPublishRequest request,
            HttpServletRequest servletRequest) {

        authorize(servletRequest);

        return response(
                producer.publish(
                        request.key(),
                        request.message()
                )
        );
    }

    @PostMapping("/publish-json")
    public DeferredResult<ResponseEntity<?>> publishJson(
            @Valid @RequestBody KafkaPublishRequest request,
            HttpServletRequest servletRequest) {

        authorize(servletRequest);

        return response(
                producer.publishJson(
                        request.key(),
                        request.message()
                )
        );
    }

    private void authorize(HttpServletRequest request) {

        System.out.println("====== KAFKA AUTH DEBUG ======");

        System.out.println("Remote address: " + request.getRemoteAddr());

        System.out.println("Configured customer ID: " + allowedCustomerId);

        System.out.println("Actual customer ID: " + Customers.current().id());

        boolean local = Set.of(
                "127.0.0.1",
                "::1",
                "0:0:0:0:0:0:0:1"
        ).contains(request.getRemoteAddr());

        if (!local
                || allowedCustomerId <= 0
                || Customers.current().id() != allowedCustomerId) {

            throw OrderException.forbidden();
        }
    }

    private DeferredResult<ResponseEntity<?>> response(
            CompletableFuture<SendResult<String, String>> future) {

        DeferredResult<ResponseEntity<?>> deferred =
                new DeferredResult<>(20000L);

        deferred.onTimeout(() -> deferred.setResult(
                error(
                        503,
                        "Kafka publication outcome is unknown"
                )
        ));

        future.whenComplete((result, exception) -> {

            if (exception != null) {

                Throwable cause = unwrap(exception);

                if (cause instanceof
                        org.apache.kafka.common.errors.SerializationException
                        || cause instanceof
                        tools.jackson.core.JacksonException) {

                    deferred.setResult(
                            error(500, "Message serialization failed")
                    );

                } else if (cause instanceof
                        org.apache.kafka.common.KafkaException
                        || cause instanceof
                        org.springframework.kafka.KafkaException) {

                    deferred.setResult(
                            error(
                                    503,
                                    "Kafka publication could not be confirmed"
                            )
                    );

                } else {

                    deferred.setResult(
                            error(500, "Unexpected publishing error")
                    );
                }

                return;
            }

            var metadata = result.getRecordMetadata();

            deferred.setResult(
                    ResponseEntity.ok(
                            new KafkaPublishResponse(
                                    "PUBLISHED",
                                    metadata.topic(),
                                    metadata.partition(),
                                    metadata.offset(),
                                    result.getProducerRecord().key()
                            )
                    )
            );
        });

        return deferred;
    }

    private Throwable unwrap(Throwable exception) {

        while ((exception instanceof CompletionException
                || exception instanceof ExecutionException)
                && exception.getCause() != null) {

            exception = exception.getCause();
        }

        return exception;
    }

    private ResponseEntity<?> error(
            int status,
            String message) {

        return ResponseEntity.status(status).body(
                Map.of(
                        "status", status,
                        "message", message
                )
        );
    }
}