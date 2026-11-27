package com.pedidos360.catalog.config;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.pedidos360.catalog.events.DeadLetterPublisher;
import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Errores de los @KafkaListener: 2 reintentos separados por 400 ms y, si sigue fallando, el mensaje
 * va a <topic>.DLT. Un mensaje ilegible o inválido va directo a la DLT (reintentarlo no lo arregla).
 */
@Configuration
@ConditionalOnProperty(name = "pedidos360.kafka.local-consumer", havingValue = "true")
public class KafkaErrorConfig {

    @Bean
    public DefaultErrorHandler errorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                // partición -1: la elige Kafka, así la DLT puede tener otra cantidad de particiones
                (registro, error) -> new TopicPartition(registro.topic() + DeadLetterPublisher.SUFIJO, -1));
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, new FixedBackOff(400L, 2L));
        handler.addNotRetryableExceptions(JsonProcessingException.class, IllegalArgumentException.class);
        return handler;
    }
}
