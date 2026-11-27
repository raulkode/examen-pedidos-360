package com.pedidos360.analytics;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.TestInputTopic;
import org.apache.kafka.streams.TestOutputTopic;
import org.apache.kafka.streams.TopologyTestDriver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/** Prueba la topología completa en memoria, sin broker. */
class PedidoTopologyTest {

    private static final Instant T0 = Instant.parse("2026-12-01T12:00:05Z");

    private final ObjectMapper mapper = new ObjectMapper();

    @TempDir
    Path estado;

    private TopologyTestDriver driver;
    private TestInputTopic<String, String> entrada;
    private TestOutputTopic<String, String> validos;
    private TestOutputTopic<String, String> invalidos;
    private TestOutputTopic<String, String> kpi;

    @BeforeEach
    void preparar() {
        StreamsBuilder builder = new StreamsBuilder();
        new PedidoTopology(mapper, "entrada", "validos", "invalidos", "kpi",
                Duration.ofMinutes(1), Duration.ofSeconds(15)).construir(builder);

        Properties config = new Properties();
        config.put(StreamsConfig.APPLICATION_ID_CONFIG, "prueba");
        config.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "sin-broker:9092");
        config.put(StreamsConfig.STATE_DIR_CONFIG, estado.toString());
        config.put(StreamsConfig.DEFAULT_KEY_SERDE_CLASS_CONFIG, Serdes.StringSerde.class);
        config.put(StreamsConfig.DEFAULT_VALUE_SERDE_CLASS_CONFIG, Serdes.StringSerde.class);
        driver = new TopologyTestDriver(builder.build(), config);

        entrada = driver.createInputTopic("entrada", new StringSerializer(), new StringSerializer());
        validos = driver.createOutputTopic("validos", new StringDeserializer(), new StringDeserializer());
        invalidos = driver.createOutputTopic("invalidos", new StringDeserializer(), new StringDeserializer());
        kpi = driver.createOutputTopic("kpi", new StringDeserializer(), new StringDeserializer());
    }

    @AfterEach
    void cerrar() {
        driver.close();
    }

    private static String pedido(long id, long productoId, int cantidad) {
        return """
                {"eventId":"pedido-%d","tipo":"PedidoAceptado","version":1,"pedidoId":%d,
                 "items":[{"productoId":%d,"cantidad":%d}]}""".formatted(id, id, productoId, cantidad);
    }

    @Test
    void unPedidoValidoVaAlTopicDeValidos() {
        entrada.pipeInput("1", pedido(1, 7, 2), T0);

        assertThat(validos.readValuesToList()).hasSize(1);
        assertThat(invalidos.isEmpty()).isTrue();
    }

    @Test
    void losPedidosInvalidosVanASuRutaConElMotivoYNoCuentanEnElKpi() throws Exception {
        entrada.pipeInput("1", "esto no es json", T0);
        entrada.pipeInput("2", pedido(2, 7, 0), T0);
        entrada.pipeInput("3", "{\"eventId\":\"pedido-3\",\"pedidoId\":3,\"items\":[]}", T0);

        List<String> rechazados = invalidos.readValuesToList();
        assertThat(rechazados).hasSize(3);
        assertThat(mapper.readTree(rechazados.get(0)).get("motivo").asText()).isEqualTo("JSON ilegible");
        assertThat(mapper.readTree(rechazados.get(1)).get("motivo").asText()).contains("cantidad");
        assertThat(validos.isEmpty()).isTrue();
        assertThat(kpi.isEmpty()).isTrue();
    }

    @Test
    void dosPedidosEnLaMismaVentanaActualizanElKpiDosVeces() throws Exception {
        entrada.pipeInput("1", pedido(1, 7, 2), T0);
        entrada.pipeInput("2", pedido(2, 7, 3), T0.plusSeconds(20));

        var actualizaciones = kpi.readKeyValuesToList();
        assertThat(actualizaciones).hasSize(2);
        assertThat(actualizaciones.get(0).key).isEqualTo("7@2026-12-01T12:00:00Z");

        JsonNode ultimo = mapper.readTree(actualizaciones.get(1).value);
        assertThat(ultimo.get("pedidos").asLong()).isEqualTo(2);
        assertThat(ultimo.get("unidades").asLong()).isEqualTo(5);
    }

    @Test
    void unMinutoDespuesEmpiezaUnaVentanaNueva() throws Exception {
        entrada.pipeInput("1", pedido(1, 7, 2), T0);
        entrada.pipeInput("2", pedido(2, 7, 3), T0.plusSeconds(70));

        var actualizaciones = kpi.readKeyValuesToList();
        assertThat(actualizaciones.get(1).key).isEqualTo("7@2026-12-01T12:01:00Z");
        assertThat(mapper.readTree(actualizaciones.get(1).value).get("pedidos").asLong()).isEqualTo(1);
    }

    @Test
    void unEventoAtrasadoEntraSoloDentroDeLaGracia() {
        entrada.pipeInput("1", pedido(1, 7, 1), T0.plusSeconds(60));   // 12:01:05, avanza el reloj del stream
        entrada.pipeInput("2", pedido(2, 7, 1), T0);                   // ventana 12:00 aún en gracia
        assertThat(kpi.readValuesToList()).hasSize(2);

        entrada.pipeInput("3", pedido(3, 7, 1), T0.plusSeconds(75));   // 12:01:20, la ventana 12:00 se cierra
        kpi.readValuesToList();
        entrada.pipeInput("4", pedido(4, 7, 1), T0);                   // demasiado tarde: se descarta
        assertThat(kpi.isEmpty()).isTrue();
    }
}
