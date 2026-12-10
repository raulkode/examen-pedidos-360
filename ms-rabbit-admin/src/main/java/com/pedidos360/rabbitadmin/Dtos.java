package com.pedidos360.rabbitadmin;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import java.util.Map;

/** Entradas y salidas de la API. */
public final class Dtos {

    private Dtos() {
    }

    private static final String NOMBRE = "[a-zA-Z0-9][a-zA-Z0-9._-]{0,200}";

    public record CrearCola(
            @Pattern(regexp = NOMBRE, message = "nombre de cola no válido") String nombre,
            Boolean durable,
            /** Si se indica, los mensajes rechazados o vencidos de esta cola van a ese exchange (y ahí a su DLQ). */
            String deadLetterExchange,
            String deadLetterRoutingKey,
            @Min(1) Long ttlMs) {
    }

    public record CrearExchange(
            @Pattern(regexp = NOMBRE, message = "nombre de exchange no válido") String nombre,
            @Pattern(regexp = "direct|topic|fanout|headers", message = "tipo debe ser direct, topic, fanout o headers") String tipo,
            Boolean durable) {
    }

    public record CrearBinding(@NotBlank String exchange, @NotBlank String cola, String routingKey) {
    }

    public record Nodo(String nombre, boolean enEjecucion, long memoriaUsada, long discoLibre) {
    }

    public record Cola(String nombre, String estado, long mensajes, long consumidores, String nodo, boolean durable,
                       String politica, Map<String, Object> argumentos) {
    }

    public record Exchange(String nombre, String tipo, boolean durable) {
    }

    public record Binding(String origen, String destino, String tipoDestino, String routingKey) {
    }

    public record Resumen(String cluster, String versionRabbit, int nodos, int colas, int exchanges, long mensajesTotales) {
    }
}
