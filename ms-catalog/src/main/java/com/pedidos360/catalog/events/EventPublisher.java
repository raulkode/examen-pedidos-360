package com.pedidos360.catalog.events;

/**
 * Salida de eventos hacia Kafka (en AWS: broker en una EC2). Con la propiedad pedidos360.kafka.enabled=true publica de verdad
 * (KafkaEventPublisher); si no, solo deja un log (LogEventPublisher).
 *
 * Kafka es el único bus entre los servicios: no hay SNS, SQS ni puente. Las Lambdas consumidoras se disparan
 * directamente desde el topic (event source mapping de Kafka).
 */
public interface EventPublisher {

    /**
     * @param tipo        tipo de evento (PedidoAceptado, StockDescontado, StockRechazado); define el topic
     *                    y viaja también en el cuerpo JSON y en el header "tipo" del mensaje
     * @param mensajeJson cuerpo del evento serializado como JSON
     */
    void publicar(String tipo, String mensajeJson);
}
