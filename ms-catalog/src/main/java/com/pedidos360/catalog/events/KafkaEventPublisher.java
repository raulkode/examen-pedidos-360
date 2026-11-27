package com.pedidos360.catalog.events;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Publica en un topic de Kafka y ESPERA el ack del broker (acks=all) antes de volver.
 * Eso importa por dos motivos:
 *  - el outbox (ms-orders) solo marca el evento como publicado si el broker lo aceptó de verdad;
 *  - en Lambda no se puede publicar "en segundo plano": al terminar la invocación el entorno se congela.
 *
 * Servidores y autenticación vienen de spring.kafka.* (KAFKA_BOOTSTRAP_SERVERS; sin autenticación en AWS; IAM solo con el perfil msk).
 * La conexión se abre en el primer uso y se reutiliza mientras el contenedor de Lambda siga caliente.
 *
 * La clave del mensaje es el pedidoId: todos los eventos de un mismo pedido caen en la misma partición y
 * se procesan en orden.
 */
@Component
@ConditionalOnProperty(name = "pedidos360.kafka.enabled", havingValue = "true")
public class KafkaEventPublisher implements EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaEventPublisher.class);
    private static final long ENVIO_TIMEOUT_SEGUNDOS = 10;

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final String pedidoAceptadoTopic;
    private final String stockResultadoTopic;

    public KafkaEventPublisher(KafkaTemplate<String, String> kafkaTemplate,
                               ObjectMapper objectMapper,
                               @Value("${pedidos360.kafka.pedido-aceptado-topic}") String pedidoAceptadoTopic,
                               @Value("${pedidos360.kafka.stock-resultado-topic}") String stockResultadoTopic) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.pedidoAceptadoTopic = pedidoAceptadoTopic;
        this.stockResultadoTopic = stockResultadoTopic;
    }

    /** tipo de evento (el que viaja en el JSON) -> topic. */
    String topicPara(String tipo) {
        return switch (tipo) {
            case "PedidoAceptado" -> pedidoAceptadoTopic;
            case "StockDescontado", "StockRechazado" -> stockResultadoTopic;
            default -> throw new IllegalArgumentException("Tipo de evento sin topic: " + tipo);
        };
    }

    @Override
    public void publicar(String tipo, String mensajeJson) {
        String topic = topicPara(tipo);
        ProducerRecord<String, String> registro = new ProducerRecord<>(topic, claveDe(mensajeJson), mensajeJson);
        registro.headers().add("tipo", tipo.getBytes(StandardCharsets.UTF_8));

        try {
            SendResult<String, String> resultado = kafkaTemplate.send(registro).get(ENVIO_TIMEOUT_SEGUNDOS, TimeUnit.SECONDS);
            log.info("Evento {} publicado en Kafka (topic={}, partición={}, offset={})", tipo, topic,
                    resultado.getRecordMetadata().partition(), resultado.getRecordMetadata().offset());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Se interrumpió el envío del evento " + tipo + " a Kafka", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Kafka no confirmó el evento " + tipo + " (topic " + topic + "): " + e, e);
        }
    }

    /** pedidoId como clave de partición; si el JSON no lo trae, el eventId. */
    private String claveDe(String mensajeJson) {
        try {
            JsonNode json = objectMapper.readTree(mensajeJson);
            JsonNode clave = json.hasNonNull("pedidoId") ? json.get("pedidoId") : json.get("eventId");
            return clave == null ? null : clave.asText();
        } catch (Exception e) {
            return null;
        }
    }
}
