package com.pedidos360.analytics;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.common.utils.Bytes;
import org.apache.kafka.streams.KeyValue;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.Grouped;
import org.apache.kafka.streams.kstream.KStream;
import org.apache.kafka.streams.kstream.Materialized;
import org.apache.kafka.streams.kstream.Produced;
import org.apache.kafka.streams.kstream.TimeWindows;
import org.apache.kafka.streams.state.WindowStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.support.serializer.JsonSerde;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Topología Kafka Streams:
 *
 * <pre>
 *   pedido-aceptado --validar--+-- inválido --> pedidos-invalidos  (con el motivo)
 *                              +-- válido ----> pedidos-validos
 *                                      |  un registro por item, clave = productoId
 *                                      v
 *                          ventana de 1 minuto (+15 s de gracia)
 *                                      v
 *                                kpi-producto  (pedidos y unidades)
 * </pre>
 *
 * Lee el mismo topic que la Lambda de stock, pero con su propio application.id (consumer group):
 * ambos reciben todos los mensajes y no se estorban.
 */
@Component
public class PedidoTopology {

    private static final Logger log = LoggerFactory.getLogger(PedidoTopology.class);

    private final ObjectMapper objectMapper;
    private final String entrada;
    private final String validos;
    private final String invalidos;
    private final String kpi;
    private final Duration ventana;
    private final Duration gracia;

    public PedidoTopology(ObjectMapper objectMapper,
                          @Value("${pedidos360.kafka.pedido-aceptado-topic}") String entrada,
                          @Value("${pedidos360.kafka.validos-topic}") String validos,
                          @Value("${pedidos360.kafka.invalidos-topic}") String invalidos,
                          @Value("${pedidos360.kafka.kpi-topic}") String kpi,
                          @Value("${pedidos360.kpi.ventana}") Duration ventana,
                          @Value("${pedidos360.kpi.gracia}") Duration gracia) {
        this.objectMapper = objectMapper;
        this.entrada = entrada;
        this.validos = validos;
        this.invalidos = invalidos;
        this.kpi = kpi;
        this.ventana = ventana;
        this.gracia = gracia;
    }

    /** Resultado de leer un mensaje: o trae el pedido, o trae el motivo del rechazo. */
    private record Lectura(String original, PedidoEvento pedido, String motivo) {
        boolean valida() {
            return motivo == null;
        }
    }

    @Autowired
    public void construir(StreamsBuilder builder) {
        KStream<String, Lectura> lecturas = builder
                .stream(entrada, Consumed.with(Serdes.String(), Serdes.String()))
                .mapValues(this::leer);

        lecturas.filterNot((clave, l) -> l.valida())
                .peek((clave, l) -> log.warn("Pedido inválido (clave {}): {}", clave, l.motivo()))
                .mapValues(l -> json(Map.of("motivo", l.motivo(), "original", l.original() == null ? "" : l.original())))
                .to(invalidos, Produced.with(Serdes.String(), Serdes.String()));

        KStream<String, Lectura> correctas = lecturas.filter((clave, l) -> l.valida());

        correctas.mapValues(Lectura::original)
                .to(validos, Produced.with(Serdes.String(), Serdes.String()));

        correctas.flatMap((clave, l) -> porProducto(l.pedido()))
                .groupByKey(Grouped.with(Serdes.String(), Serdes.Integer()))
                .windowedBy(TimeWindows.ofSizeAndGrace(ventana, gracia))
                .aggregate(Acumulado::cero,
                        (productoId, cantidad, acumulado) -> acumulado.sumar(cantidad),
                        Materialized.<String, Acumulado, WindowStore<Bytes, byte[]>>as("kpi-por-producto")
                                .withKeySerde(Serdes.String())
                                .withValueSerde(new JsonSerde<>(Acumulado.class, objectMapper).noTypeInfo()))
                .toStream()
                .map((claveVentana, acumulado) -> {
                    String productoId = claveVentana.key();
                    String inicio = Instant.ofEpochMilli(claveVentana.window().start()).toString();
                    String fin = Instant.ofEpochMilli(claveVentana.window().end()).toString();
                    KpiProducto indicador = new KpiProducto(Long.valueOf(productoId), inicio, fin,
                            acumulado.pedidos(), acumulado.unidades());
                    return KeyValue.pair(productoId + "@" + inicio, json(indicador));
                })
                .peek((clave, valor) -> log.info("KPI {} -> {}", clave, valor))
                .to(kpi, Produced.with(Serdes.String(), Serdes.String()));
    }

    private Lectura leer(String valor) {
        if (valor == null) {
            return new Lectura(null, null, "mensaje sin contenido");
        }
        try {
            PedidoEvento pedido = objectMapper.readValue(valor, PedidoEvento.class);
            if (pedido == null) {
                return new Lectura(valor, null, "mensaje sin contenido");
            }
            return new Lectura(valor, pedido, pedido.motivoInvalido());
        } catch (JsonProcessingException e) {
            return new Lectura(valor, null, "JSON ilegible");
        }
    }

    /** Un registro por item, con clave productoId: Streams reparticiona para sumar por producto. */
    private List<KeyValue<String, Integer>> porProducto(PedidoEvento pedido) {
        return pedido.items().stream()
                .map(i -> KeyValue.pair(String.valueOf(i.productoId()), i.cantidad()))
                .toList();
    }

    private String json(Object valor) {
        try {
            return objectMapper.writeValueAsString(valor);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo serializar " + valor, e);
        }
    }
}
