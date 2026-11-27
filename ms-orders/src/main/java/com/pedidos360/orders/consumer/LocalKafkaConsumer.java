package com.pedidos360.orders.consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * SOLO para desarrollo local (KAFKA_ENABLED=true y KAFKA_LOCAL_CONSUMER=true con un Kafka en Docker):
 * escucha el topic pedidos360.stock-resultado y confirma o cancela el pedido (lo que en AWS hace la Lambda disparada por Kafka).
 * Así se puede probar el flujo completo sin AWS. En AWS este componente NO se crea: ahí el procesamiento
 * lo hace la Lambda ms-orders-stock-result-consumer, disparada directamente desde el topic.
 */
@Component
@ConditionalOnProperty(name = "pedidos360.kafka.local-consumer", havingValue = "true")
public class LocalKafkaConsumer {

    private static final Logger log = LoggerFactory.getLogger(LocalKafkaConsumer.class);

    private final StockResultProcessor processor;

    public LocalKafkaConsumer(StockResultProcessor processor) {
        this.processor = processor;
    }

    @KafkaListener(topics = "${pedidos360.kafka.stock-resultado-topic}")
    public void alRecibir(String cuerpo) throws Exception {
        log.info("[local] Mensaje recibido de Kafka: {}", cuerpo);
        processor.procesar(cuerpo);
    }
}
