package com.pedidos360.analytics;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** La aplicación completa contra un clúster embebido de 3 brokers, como el de Docker. */
@SpringBootTest(properties = {
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
        "spring.kafka.producer.key-serializer=org.apache.kafka.common.serialization.StringSerializer",
        "spring.kafka.producer.value-serializer=org.apache.kafka.common.serialization.StringSerializer",
        "spring.kafka.streams.state-dir=target/estado-streams",
        "pedidos360.kafka.replicas=3",
        "spring.kafka.streams.replication-factor=3"
})
@EmbeddedKafka(kraft = true, count = 3)
class ClusterExtremoAExtremoTest {

    @Autowired
    EmbeddedKafkaBroker broker;

    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    KafkaAdmin kafkaAdmin;

    @Test
    void creaLosTopicsCon3ReplicasYPublicaElKpi() throws Exception {
        try (AdminClient admin = AdminClient.create(kafkaAdmin.getConfigurationProperties())) {
            Map<String, TopicDescription> topics = admin.describeTopics(List.of(
                    "pedidos360.pedido-aceptado", "pedidos360.kpi-producto")).allTopicNames().get();
            topics.values().forEach(t -> {
                assertThat(t.partitions()).hasSize(3);
                assertThat(t.partitions().get(0).replicas()).hasSize(3);
            });
        }

        Map<String, Object> props = KafkaTestUtils.consumerProps("lector-kpi", "false", broker);
        props.put("auto.offset.reset", "earliest");
        try (Consumer<String, String> lector = new DefaultKafkaConsumerFactory<>(
                props, new StringDeserializer(), new StringDeserializer()).createConsumer()) {
            lector.subscribe(List.of("pedidos360.kpi-producto"));

            kafkaTemplate.send("pedidos360.pedido-aceptado", "1", """
                    {"eventId":"pedido-1","pedidoId":1,"items":[{"productoId":7,"cantidad":4}]}""").get();

            ConsumerRecord<String, String> kpi = KafkaTestUtils.getSingleRecord(
                    lector, "pedidos360.kpi-producto", Duration.ofSeconds(60));
            assertThat(kpi.key()).startsWith("7@");
            assertThat(kpi.value()).contains("\"pedidos\":1").contains("\"unidades\":4");
        }
    }
}
