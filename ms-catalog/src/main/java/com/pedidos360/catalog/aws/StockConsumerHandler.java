package com.pedidos360.catalog.aws;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.KafkaEvent;
import com.pedidos360.catalog.CatalogApplication;
import com.pedidos360.catalog.consumer.LoteKafka;
import com.pedidos360.catalog.consumer.StockEventProcessor;
import com.pedidos360.catalog.events.DeadLetterPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Lambda CONSUMIDORA del topic de Kafka "pedidos360.pedido-aceptado" (disparador: Apache Kafka, no API Gateway).
 *
 * Configuración en Lambda:
 *   - Handler: com.pedidos360.catalog.aws.StockConsumerHandler::handleRequest
 *   - Runtime: Java 21, mismo jar "-aws.jar" que la Lambda de la API
 *   - Variables: las mismas del README (incluye KAFKA_BOOTSTRAP_SERVERS)
 *   - Disparador: el broker Kafka (EC2) y el topic (event source mapping), dentro de la misma VPC
 *
 * Arranca el contexto Spring SIN servidor web (no hay HTTP aquí): por eso SecurityConfig y
 * AwsCorsFilter llevan @ConditionalOnWebApplication.
 *
 * Qué se reintenta y qué no: Lambda entrega un lote por partición y, si el handler lanza una excepción,
 * reintenta el lote completo. Por eso:
 *  - mensaje ilegible o inválido (JSON roto, faltan campos): va a <topic>.DLT y se sigue con el resto;
 *    reintentarlo no lo arregla y bloquearía la partición;
 *  - falla técnica (RDS caída, Kafka no confirma): se propaga la excepción y Lambda reintenta el lote.
 *    El procesamiento es idempotente, así que repetir mensajes ya procesados es seguro.
 */
public class StockConsumerHandler implements RequestHandler<KafkaEvent, Void> {

    private static final Logger log = LoggerFactory.getLogger(StockConsumerHandler.class);

    private static final StockEventProcessor processor;
    private static final DeadLetterPublisher deadLetter;

    static {
        // ServerlessAutoConfiguration (viene con aws-serverless-java-container) asume un contexto web y
        // revienta con ClassCastException si no lo hay: en la consumidora se excluye explícitamente.
        ConfigurableApplicationContext context = new SpringApplicationBuilder(CatalogApplication.class)
                .web(WebApplicationType.NONE)
                .properties("spring.autoconfigure.exclude="
                        + "org.springframework.cloud.function.serverless.web.ServerlessAutoConfiguration")
                .run();
        processor = context.getBean(StockEventProcessor.class);
        deadLetter = context.getBean(DeadLetterPublisher.class);
    }

    @Override
    public Void handleRequest(KafkaEvent event, Context context) {
        int total = LoteKafka.procesar(event, processor::procesar, deadLetter);
        log.info("Mensajes procesados de Kafka: {}", total);
        return null;
    }
}
