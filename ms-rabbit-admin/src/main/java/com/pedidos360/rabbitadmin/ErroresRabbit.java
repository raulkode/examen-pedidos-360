package com.pedidos360.rabbitadmin;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

/** Traduce los errores de RabbitMQ a códigos HTTP. */
@RestControllerAdvice
public class ErroresRabbit {

    @ExceptionHandler(RestClientResponseException.class)
    public ProblemDetail deRabbit(RestClientResponseException e) {
        HttpStatusCode estado = e.getStatusCode();
        // RabbitMQ responde 400 si, por ejemplo, la cola ya existe con otros argumentos
        HttpStatus traducido = estado.value() == 404 ? HttpStatus.NOT_FOUND
                : estado.is4xxClientError() ? HttpStatus.BAD_REQUEST : HttpStatus.BAD_GATEWAY;
        return ProblemDetail.forStatusAndDetail(traducido, "RabbitMQ respondió " + estado.value() + ": " + e.getResponseBodyAsString());
    }

    @ExceptionHandler(ResourceAccessException.class)
    public ProblemDetail sinRespuesta(ResourceAccessException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "No se pudo conectar con RabbitMQ: " + e.getMessage());
    }

    @ExceptionHandler(RabbitManagementClient.BindingNoExiste.class)
    public ProblemDetail noExiste(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail invalido(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }
}
