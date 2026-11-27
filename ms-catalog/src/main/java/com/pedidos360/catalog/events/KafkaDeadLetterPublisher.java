package com.pedidos360.catalog.events;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/** Publica en la DLT y espera la confirmación; si falla lanza excepción para que el lote se reintente. */
@Component
@ConditionalOnProperty(name = "pedidos360.kafka.enabled", havingValue = "true")
public class KafkaDeadLetterPublisher implements DeadLetterPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaDeadLetterPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;

    public KafkaDeadLetterPublisher(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @Override
    public void enviar(String topicOrigen, String clave, String valor, Exception causa) {
        String destino = topicOrigen + SUFIJO;
        ProducerRecord<String, String> registro = new ProducerRecord<>(destino, clave, valor);
        registro.headers().add("error", String.valueOf(causa.getMessage()).getBytes(StandardCharsets.UTF_8));
        registro.headers().add("topic-origen", topicOrigen.getBytes(StandardCharsets.UTF_8));
        try {
            kafkaTemplate.send(registro).get(10, TimeUnit.SECONDS);
            log.warn("Mensaje enviado a {}: {}", destino, causa.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Se interrumpió el envío a " + destino, e);
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo enviar el mensaje a " + destino + ": " + e, e);
        }
    }
}
