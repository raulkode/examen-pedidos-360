package com.pedidos360.admin;

import org.junit.jupiter.api.Test;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.IntegerDeserializer;
import org.apache.kafka.common.serialization.IntegerSerializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contra un clúster embebido de 3 brokers: topics de 3 particiones y 3 réplicas. */
@SpringBootTest(properties = "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}")
@AutoConfigureMockMvc
@EmbeddedKafka(kraft = true, count = 3)
class KafkaAdminApiTest {

    @Autowired
    MockMvc mvc;

    /** El token real lo valida Cognito; aquí se simula. */
    @MockBean
    JwtDecoder jwtDecoder;

    @Autowired
    EmbeddedKafkaBroker broker;

    private static RequestPostProcessor admin() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private static String topic(String nombre) {
        return "{\"nombre\":\"" + nombre + "\",\"particiones\":3,\"replicas\":3,"
                + "\"config\":{\"retention.ms\":\"86400000\",\"min.insync.replicas\":\"2\"}}";
    }

    @Test
    void muestraLosTresBrokersDelCluster() throws Exception {
        mvc.perform(get("/api/kafka/cluster").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.brokers.length()").value(3));
    }

    @Test
    void sinTokenEs401YConOtroRolEs403() throws Exception {
        mvc.perform(get("/api/kafka/topics")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/kafka/topics").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CLIENTE"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void creaDosTopicsCon3ParticionesY3ReplicasYLosAdministra() throws Exception {
        for (String nombre : new String[]{"demo.pedidos", "demo.pagos"}) {
            mvc.perform(post("/api/kafka/topics").with(admin())
                            .contentType(MediaType.APPLICATION_JSON).content(topic(nombre)))
                    .andExpect(status().isCreated());
        }
        Thread.sleep(1000); // los metadatos tardan un instante en propagarse a los 3 brokers

        mvc.perform(get("/api/kafka/topics").with(admin()))
                .andExpect(jsonPath("$", hasItem("demo.pagos")));
        mvc.perform(get("/api/kafka/topics/demo.pedidos").with(admin()))
                .andExpect(jsonPath("$.particiones").value(3))
                .andExpect(jsonPath("$.replicas").value(3))
                .andExpect(jsonPath("$.detalle[0].sincronizadas.length()").value(3))
                .andExpect(jsonPath("$.config['retention.ms']").value("86400000"));

        mvc.perform(patch("/api/kafka/topics/demo.pedidos/config").with(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"config\":{\"cleanup.policy\":\"compact\"}}"))
                .andExpect(status().isNoContent());
        Thread.sleep(1000);
        mvc.perform(get("/api/kafka/topics/demo.pedidos").with(admin()))
                .andExpect(jsonPath("$.config['cleanup.policy']").value("compact"));

        mvc.perform(post("/api/kafka/topics").with(admin())
                        .contentType(MediaType.APPLICATION_JSON).content(topic("demo.pedidos")))
                .andExpect(status().isConflict());

        mvc.perform(delete("/api/kafka/topics/demo.pagos").with(admin())).andExpect(status().isNoContent());
        mvc.perform(delete("/api/kafka/topics/__consumer_offsets").with(admin())).andExpect(status().isBadRequest());
        mvc.perform(get("/api/kafka/topics/no-existe").with(admin())).andExpect(status().isNotFound());
    }

    @Test
    void muestraElLagDeUnConsumerGroup() throws Exception {
        mvc.perform(post("/api/kafka/topics").with(admin())
                        .contentType(MediaType.APPLICATION_JSON).content(topic("demo.lag")))
                .andExpect(status().isCreated());

        // 5 mensajes publicados y el grupo confirma solo hasta el offset 2: lag = 3
        Map<String, Object> props = KafkaTestUtils.producerProps(broker);
        try (var productor = new KafkaProducer<>(props, new IntegerSerializer(), new StringSerializer())) {
            for (int i = 0; i < 5; i++) {
                productor.send(new ProducerRecord<>("demo.lag", 0, i, "m" + i)).get();
            }
        }
        Map<String, Object> consumo = KafkaTestUtils.consumerProps("grupo-demo", "false", broker);
        try (var consumidor = new KafkaConsumer<>(consumo, new IntegerDeserializer(), new StringDeserializer())) {
            consumidor.commitSync(Map.of(new TopicPartition("demo.lag", 0), new OffsetAndMetadata(2)));
        }

        mvc.perform(get("/api/kafka/grupos").with(admin()))
                .andExpect(jsonPath("$", hasItem("grupo-demo")));
        mvc.perform(get("/api/kafka/grupos/grupo-demo").with(admin()))
                .andExpect(jsonPath("$.lagTotal").value(3));
        mvc.perform(delete("/api/kafka/grupos/grupo-demo").with(admin())).andExpect(status().isNoContent());
    }
}
