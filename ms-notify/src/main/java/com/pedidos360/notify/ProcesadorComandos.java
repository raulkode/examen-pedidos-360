package com.pedidos360.notify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lógica de los 3 consumidores. En este proyecto el "envío" es simulado: se deja un log con lo que se habría hecho.
 *
 *  - Idempotente: el mismo eventId no se procesa dos veces (RabbitMQ entrega "al menos una vez").
 *  - JSON ilegible o sin eventId/type: se rechaza sin reintentar (reintentar no lo arregla) y va directo a la DLQ.
 *  - data.simularError=true: falla a propósito. Spring reintenta 3 veces y luego el mensaje va a la DLQ.
 */
@Component
public class ProcesadorComandos {

    private static final Logger log = LoggerFactory.getLogger(ProcesadorComandos.class);
    private static final int MAX_RECORDADOS = 5000;

    private final ObjectMapper objectMapper;
    private final Estadisticas estadisticas;
    private final Set<String> yaProcesados = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public ProcesadorComandos(ObjectMapper objectMapper, Estadisticas estadisticas) {
        this.objectMapper = objectMapper;
        this.estadisticas = estadisticas;
    }

    public void procesar(String cola, String cuerpo) {
        JsonNode envelope = leer(cuerpo);
        String eventId = envelope.path("eventId").asText("");
        String tipo = envelope.path("type").asText("");
        if (eventId.isBlank() || tipo.isBlank()) {
            throw new AmqpRejectAndDontRequeueException("Mensaje sin eventId o type: " + cuerpo);
        }

        JsonNode data = envelope.path("data");
        if (data.path("simularError").asBoolean(false)) {
            throw new IllegalStateException("Falla simulada al procesar " + tipo + " (eventId " + eventId + ")");
        }

        if (!yaProcesados.add(cola + ":" + eventId)) {
            estadisticas.duplicado(cola);
            log.info("[{}] eventId {} ya procesado: se ignora (idempotencia)", cola, eventId);
            return;
        }
        if (yaProcesados.size() > MAX_RECORDADOS) {
            yaProcesados.clear();
        }

        switch (cola) {
            case RabbitTopology.Q_EMAIL -> log.info("EMAIL [{}] a '{}': tu pedido {} ahora está {} (eventId {}, traceId {})",
                    tipo, data.path("cliente").asText("?"), data.path("pedidoId").asText("?"),
                    data.path("estado").asText("?"), eventId, envelope.path("traceId").asText("-"));
            case RabbitTopology.Q_KITCHEN -> log.info("COCINA [{}] ticket del pedido {}: {} (eventId {})",
                    tipo, data.path("pedidoId").asText("?"), resumirItems(data), eventId);
            case RabbitTopology.Q_INVOICE -> log.info("FACTURA [{}] generada para el pedido {} por un total de {} (eventId {})",
                    tipo, data.path("pedidoId").asText("?"), data.path("total").asText("?"), eventId);
            default -> throw new AmqpRejectAndDontRequeueException("Cola desconocida: " + cola);
        }
        estadisticas.procesado(cola);
    }

    private JsonNode leer(String cuerpo) {
        try {
            return objectMapper.readTree(cuerpo);
        } catch (Exception e) {
            throw new AmqpRejectAndDontRequeueException("JSON ilegible: " + cuerpo, e);
        }
    }

    private static String resumirItems(JsonNode data) {
        Map<String, Integer> items = new LinkedHashMap<>();
        data.path("items").forEach(i -> items.merge(i.path("producto").asText("?"), i.path("cantidad").asInt(0), Integer::sum));
        return items.toString();
    }
}
