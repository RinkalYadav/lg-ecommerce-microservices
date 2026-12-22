package com.lg.ecommerce.inventory.exception;

import jakarta.validation.ConstraintViolationException;
import java.util.Map;
import org.springframework.dao.*;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.security.access.AccessDeniedException;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.*;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private final MeterRegistry meters;
    private static final Logger log=LoggerFactory.getLogger(GlobalExceptionHandler.class);
    public GlobalExceptionHandler(MeterRegistry meters){this.meters=meters;}
    private ResponseEntity<Map<String,Object>> error(int status,String message){return ResponseEntity.status(status).body(Map.of("status",status,"message",message));}
    @ExceptionHandler(InventoryException.class) ResponseEntity<?> business(InventoryException e){if(e.getMessage().equals("Insufficient available stock"))meters.counter("inventory.insufficient.stock").increment(); return error(e.status(),e.getMessage());}
    @ExceptionHandler({MethodArgumentNotValidException.class,HttpMessageNotReadableException.class,ConstraintViolationException.class,
     MethodArgumentTypeMismatchException.class,HandlerMethodValidationException.class,MissingRequestHeaderException.class,MissingServletRequestParameterException.class})
    ResponseEntity<?> invalid(Exception e){return error(400,"Invalid request");}
    @ExceptionHandler(AccessDeniedException.class) ResponseEntity<?> denied(){return error(403,"Access denied");}
    @ExceptionHandler({OptimisticLockingFailureException.class,PessimisticLockingFailureException.class})
    ResponseEntity<?> concurrency(Exception e){meters.counter("inventory.concurrency.conflicts").increment();log.warn("Inventory concurrency conflict");return error(409,"Concurrent inventory operation; retry with the same idempotency key");}
    @ExceptionHandler(DataIntegrityViolationException.class) ResponseEntity<?> integrity(){return error(409,"Inventory database constraint conflict");}
    @ExceptionHandler({DataAccessResourceFailureException.class,org.springframework.transaction.CannotCreateTransactionException.class})
    ResponseEntity<?> unavailable(){return error(503,"Inventory database unavailable");}
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class) ResponseEntity<?> notFound(){return error(404,"Resource not found");}
    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class) ResponseEntity<?> method(){return error(405,"Method not allowed");}
    @ExceptionHandler(Exception.class) ResponseEntity<?> unexpected(Exception e){log.error("Unexpected inventory error: {}",e.getClass().getSimpleName());return error(500,"Unexpected internal error");}
}
