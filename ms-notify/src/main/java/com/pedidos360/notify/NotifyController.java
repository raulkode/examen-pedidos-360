package com.pedidos360.notify;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Solo ADMIN. Sirve para la demo: ver qué procesó cada cola y mandar un mensaje de prueba (bueno o que falla a propósito). */
@RestController
@RequestMapping("/api/notify")
public class NotifyController {

    private final Estadisticas estadisticas;
    private final AmqpAdmin admin;
    private final RabbitTemplate rabbit;
    private final DlqMonitor dlqMonitor;

    public NotifyController(Estadisticas estadisticas, AmqpAdmin admin, RabbitTemplate rabbit, DlqMonitor dlqMonitor) {
        this.estadisticas = estadisticas;
        this.admin = admin;
        this.rabbit = rabbit;
        this.dlqMonitor = dlqMonitor;
    }

    public record Prueba(@NotBlank @Pattern(regexp = "email|kitchen|invoice", message = "cola debe ser email, kitchen o invoice") String cola,
                         boolean fallar) {
    }

    /** Procesados, duplicados y cartas muertas, más los mensajes que hay ahora en cada cola. */
    @GetMapping("/estado")
    public Map<String, Object> estado() {
        Map<String, Object> colas = new LinkedHashMap<>();
        for (String cola : List.of(RabbitTopology.Q_EMAIL, RabbitTopology.Q_KITCHEN, RabbitTopology.Q_INVOICE)) {
            var info = admin.getQueueInfo(cola);
            var infoDlq = admin.getQueueInfo(cola + ".dlq");
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("enCola", info == null ? null : info.getMessageCount());
            c.put("enDlq", infoDlq == null ? null : infoDlq.getMessageCount());
            c.put("procesados", estadisticas.procesados().getOrDefault(cola, new java.util.concurrent.atomic.AtomicLong()).get());
            c.put("duplicadosIgnorados", estadisticas.duplicados().getOrDefault(cola, new java.util.concurrent.atomic.AtomicLong()).get());
            colas.put(cola, c);
        }
        return Map.of("colas", colas, "ultimasCartasMuertas", estadisticas.ultimasCartasMuertas());
    }

    /** Revisa las DLQ ahora mismo (si no, se revisan solas cada 15 s) y deja el log de lo no entregado. */
    @PostMapping("/dlq/revisar")
    public Map<String, Integer> revisarDlq() {
        Map<String, Integer> nuevos = new LinkedHashMap<>();
        for (String dlq : DlqMonitor.DLQS) {
            nuevos.put(dlq, dlqMonitor.revisar(dlq));
        }
        return nuevos;
    }

    /**
     * Publica un comando de prueba. fallar=true marca el mensaje para que el consumidor lance una excepción:
     * tras 3 intentos termina en la DLQ de esa cola.
     */
    @PostMapping("/prueba")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String, String> prueba(@Valid @RequestBody Prueba prueba) {
        String exchange;
        String routingKey;
        String tipo;
        switch (prueba.cola()) {
            case "email" -> { exchange = RabbitTopology.CMD_DIRECT; routingKey = RabbitTopology.RK_EMAIL; tipo = "EmailPrueba"; }
            case "kitchen" -> { exchange = RabbitTopology.CMD_TOPIC; routingKey = "kitchen.ticket.thermal"; tipo = "TicketPrueba"; }
            default -> { exchange = RabbitTopology.CMD_DIRECT; routingKey = RabbitTopology.RK_INVOICE; tipo = "FacturaPrueba"; }
        }
        String eventId = UUID.randomUUID().toString();
        String json = "{\"type\":\"" + tipo + "\",\"eventId\":\"" + eventId + "\",\"timestamp\":\"" + Instant.now()
                + "\",\"traceId\":\"" + UUID.randomUUID() + "\",\"correlationId\":\"prueba\",\"data\":{\"pedidoId\":0,"
                + "\"cliente\":\"prueba\",\"estado\":\"ACEPTADO\",\"total\":1000,\"items\":[],\"simularError\":" + prueba.fallar() + "}}";
        Message mensaje = MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setMessageId(eventId)
                .build();
        rabbit.send(exchange, routingKey, mensaje);
        return Map.of("eventId", eventId, "exchange", exchange, "routingKey", routingKey, "fallara", String.valueOf(prueba.fallar()));
    }
}
