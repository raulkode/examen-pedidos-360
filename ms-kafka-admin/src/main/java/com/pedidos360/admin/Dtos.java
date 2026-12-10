package com.pedidos360.admin;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;

import java.util.List;
import java.util.Map;

/** Entradas y salidas de la API. */
public final class Dtos {

    private Dtos() {
    }

    public record CrearTopic(
            @Pattern(regexp = "[a-zA-Z0-9][a-zA-Z0-9._-]{0,248}", message = "nombre de topic no válido") String nombre,
            @Min(1) @Max(50) int particiones,
            @Min(1) @Max(3) short replicas,
            Map<String, String> config) {
    }

    /** Por ejemplo {"config": {"retention.ms": "86400000", "cleanup.policy": "compact"}} */
    public record CambiarConfig(@NotEmpty Map<String, String> config) {
    }

    public record CambiarParticiones(@Min(1) @Max(50) int total) {
    }

    public record Particion(int numero, int lider, List<Integer> replicas, List<Integer> sincronizadas) {
    }

    public record Topic(String nombre, int particiones, int replicas, Map<String, String> config,
                        List<Particion> detalle) {
    }

    /** lag = mensajes que el grupo todavía no procesa. */
    public record Posicion(String topic, int particion, long offsetConfirmado, long offsetFinal, long lag) {
    }

    public record Grupo(String id, String estado, int miembros, long lagTotal, List<Posicion> posiciones) {
    }

    public record Broker(int id, String host, int puerto) {
    }

    /** brokers vivos del clúster y cuál es el controlador. */
    public record Cluster(String id, int controlador, List<Broker> brokers) {
    }
}
