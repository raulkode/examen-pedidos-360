package com.pedidos360.analytics;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

/** Crea los topics al arrancar si no existen (a los existentes no les cambia las réplicas). */
@Configuration
public class TopicsConfig {

    @Bean
    public KafkaAdmin.NewTopics topicsPedidos(
            @Value("${pedidos360.kafka.pedido-aceptado-topic}") String entrada,
            @Value("${pedidos360.kafka.validos-topic}") String validos,
            @Value("${pedidos360.kafka.invalidos-topic}") String invalidos,
            @Value("${pedidos360.kafka.kpi-topic}") String kpi,
            @Value("${pedidos360.kafka.stock-resultado-topic}") String resultado,
            @Value("${pedidos360.kafka.partitions}") int particiones,
            @Value("${pedidos360.kafka.replicas}") int replicas) {
        return new KafkaAdmin.NewTopics(
                topic(entrada, particiones, replicas),
                topic(validos, particiones, replicas),
                topic(invalidos, particiones, replicas),
                topic(kpi, particiones, replicas),
                topic(resultado, particiones, replicas),
                // dead letter topics de los dos consumidores
                topic(entrada + ".DLT", particiones, replicas),
                topic(resultado + ".DLT", particiones, replicas));
    }

    private NewTopic topic(String nombre, int particiones, int replicas) {
        return TopicBuilder.name(nombre).partitions(particiones).replicas(replicas).build();
    }
}
