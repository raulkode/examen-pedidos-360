package com.pedidos360.notify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.GetResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registra en el log los mensajes que cayeron en las colas de cartas muertas (DLQ).
 *
 * Los MIRA sin consumirlos (basicGet + nack con reencolado): así el log queda escrito y, además, los mensajes
 * siguen en la DLQ para verlos en la consola de RabbitMQ y reprocesarlos. Cada mensaje se registra una sola vez.
 */
@Component
public class DlqMonitor {

    private static final Logger log = LoggerFactory.getLogger(DlqMonitor.class);
    private static final int MAX_POR_REVISION = 50;
    static final List<String> DLQS = List.of(
            RabbitTopology.Q_EMAIL + ".dlq", RabbitTopology.Q_KITCHEN + ".dlq", RabbitTopology.Q_INVOICE + ".dlq");

    private final RabbitTemplate rabbit;
    private final ObjectMapper objectMapper;
    private final Estadisticas estadisticas;
    private final Set<String> vistos = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public DlqMonitor(RabbitTemplate rabbit, ObjectMapper objectMapper, Estadisticas estadisticas) {
        this.rabbit = rabbit;
        this.objectMapper = objectMapper;
        this.estadisticas = estadisticas;
    }

    @Scheduled(initialDelay = 20_000, fixedDelayString = "${pedidos360.dlq.intervalo-ms:15000}")
    public void revisarTodas() {
        for (String dlq : DLQS) {
            try {
                revisar(dlq);
            } catch (Exception e) {
                log.debug("No se pudo revisar {}: {}", dlq, e.toString());
            }
        }
    }

    /** Devuelve cuántos mensajes nuevos registró. */
    public int revisar(String dlq) {
        return rabbit.execute(channel -> {
            int nuevos = 0;
            long ultimoTag = -1;
            for (int i = 0; i < MAX_POR_REVISION; i++) {
                GetResponse r = channel.basicGet(dlq, false);
                if (r == null) {
                    break;
                }
                ultimoTag = r.getEnvelope().getDeliveryTag();
                if (registrar(dlq, r)) {
                    nuevos++;
                }
            }
            if (ultimoTag >= 0) {
                channel.basicNack(ultimoTag, true, true); // los devuelve a la DLQ: solo se miraron
            }
            return nuevos;
        });
    }

    private boolean registrar(String dlq, GetResponse r) {
        String cuerpo = new String(r.getBody(), StandardCharsets.UTF_8);
        String id = r.getProps().getMessageId() != null ? r.getProps().getMessageId() : Integer.toHexString(cuerpo.hashCode());
        if (!vistos.add(dlq + ":" + id)) {
            return false;
        }
        String tipo = "?";
        String eventId = id;
        try {
            JsonNode json = objectMapper.readTree(cuerpo);
            tipo = json.path("type").asText("?");
            eventId = json.path("eventId").asText(id);
        } catch (Exception ignorada) {
            // cuerpo ilegible: justamente por eso pudo haber llegado aquí
        }
        String motivo = "?";
        Object muertes = r.getProps().getHeaders() == null ? null : r.getProps().getHeaders().get("x-death");
        if (muertes instanceof List<?> lista && !lista.isEmpty() && lista.get(0) instanceof Map<?, ?> m) {
            motivo = m.get("reason") + " en " + m.get("queue");
        }
        String resumen = "cola=" + dlq + " tipo=" + tipo + " eventId=" + eventId + " motivo=" + motivo;
        log.warn("MENSAJE NO ENTREGADO (carta muerta) {}", resumen);
        estadisticas.cartaMuerta(dlq, resumen);
        return true;
    }
}
