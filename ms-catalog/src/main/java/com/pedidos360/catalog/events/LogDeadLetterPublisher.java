package com.pedidos360.catalog.events;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Kafka desactivado: no hay DLT, solo queda registrado en el log. */
@Component
@ConditionalOnProperty(name = "pedidos360.kafka.enabled", havingValue = "false", matchIfMissing = true)
public class LogDeadLetterPublisher implements DeadLetterPublisher {

    private static final Logger log = LoggerFactory.getLogger(LogDeadLetterPublisher.class);

    @Override
    public void enviar(String topicOrigen, String clave, String valor, Exception causa) {
        log.error("[sin Kafka] Mensaje inválido de {} ({}): {}", topicOrigen, causa.getMessage(), valor);
    }
}
