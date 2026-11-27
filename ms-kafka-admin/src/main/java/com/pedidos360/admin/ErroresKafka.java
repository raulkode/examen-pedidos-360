package com.pedidos360.admin;

import org.apache.kafka.common.errors.ApiException;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.apache.kafka.common.errors.GroupNotEmptyException;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.errors.TopicExistsException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Traduce los errores de Kafka a códigos HTTP. */
@RestControllerAdvice
public class ErroresKafka {

    @ExceptionHandler({UnknownTopicOrPartitionException.class, GroupIdNotFoundException.class})
    public ProblemDetail noExiste(Exception e) {
        return problema(HttpStatus.NOT_FOUND, e);
    }

    @ExceptionHandler({TopicExistsException.class, GroupNotEmptyException.class})
    public ProblemDetail conflicto(Exception e) {
        return problema(HttpStatus.CONFLICT, e);
    }

    @ExceptionHandler(TimeoutException.class)
    public ProblemDetail sinRespuesta(Exception e) {
        return problema(HttpStatus.SERVICE_UNAVAILABLE, e);
    }

    @ExceptionHandler({ApiException.class, IllegalArgumentException.class})
    public ProblemDetail peticionInvalida(Exception e) {
        return problema(HttpStatus.BAD_REQUEST, e);
    }

    private static ProblemDetail problema(HttpStatus estado, Exception e) {
        return ProblemDetail.forStatusAndDetail(estado, String.valueOf(e.getMessage()));
    }
}
