package com.pedidos360.catalog.consumer;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** De extremo a extremo con un broker embebido: un mensaje ilegible termina en la DLT. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
        "pedidos360.kafka.enabled=true",
        "pedidos360.kafka.local-consumer=true",
        // ServerlessAutoConfiguration asume contexto web (igual que en las Lambdas consumidoras)
        "spring.autoconfigure.exclude=org.springframework.cloud.function.serverless.web.ServerlessAutoConfiguration"
})
@EmbeddedKafka(kraft = true, partitions = 3, topics = {"pedidos360.pedido-aceptado", "pedidos360.pedido-aceptado.DLT"})
class DeadLetterTopicTest {

    @Autowired
    EmbeddedKafkaBroker broker;

    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;

    @Test
    void unMensajeIlegibleVaALaDlt() throws Exception {
        Map<String, Object> props = KafkaTestUtils.consumerProps("lector-dlt", "false", broker);
        try (Consumer<String, String> lector = new DefaultKafkaConsumerFactory<>(
                props, new StringDeserializer(), new StringDeserializer()).createConsumer()) {
            broker.consumeFromAnEmbeddedTopic(lector, "pedidos360.pedido-aceptado.DLT");

            kafkaTemplate.send("pedidos360.pedido-aceptado", "99", "esto no es json").get();

            ConsumerRecord<String, String> muerto =
                    KafkaTestUtils.getSingleRecord(lector, "pedidos360.pedido-aceptado.DLT", Duration.ofSeconds(30));
            assertThat(muerto.value()).isEqualTo("esto no es json");
            assertThat(muerto.key()).isEqualTo("99");
            assertThat(new String(muerto.headers().lastHeader("kafka_dlt-original-topic").value(),
                    StandardCharsets.UTF_8)).isEqualTo("pedidos360.pedido-aceptado");
        }
    }
}
