package com.pedidos360.admin;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.ConsumerGroupDescription;
import org.apache.kafka.clients.admin.ConsumerGroupListing;
import org.apache.kafka.clients.admin.ListOffsetsResult;
import org.apache.kafka.clients.admin.NewPartitions;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.ConfigResource;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

@Service
public class KafkaAdminService {

    private static final List<String> CONFIG_VISIBLE = List.of(
            "cleanup.policy", "retention.ms", "retention.bytes", "min.insync.replicas", "max.message.bytes");

    private final AdminClient admin;

    public KafkaAdminService(AdminClient admin) {
        this.admin = admin;
    }

    public Dtos.Cluster cluster() {
        var descripcion = admin.describeCluster();
        List<Dtos.Broker> brokers = esperar(descripcion.nodes()).stream()
                .sorted(Comparator.comparingInt(Node::id))
                .map(n -> new Dtos.Broker(n.id(), n.host(), n.port()))
                .toList();
        Node controlador = esperar(descripcion.controller());
        return new Dtos.Cluster(esperar(descripcion.clusterId()), controlador == null ? -1 : controlador.id(), brokers);
    }

    public List<String> listarTopics() {
        return esperar(admin.listTopics().names()).stream().sorted().toList();
    }

    public Dtos.Topic describir(String nombre) {
        TopicDescription descripcion = esperar(admin.describeTopics(List.of(nombre)).topicNameValues().get(nombre));
        ConfigResource recurso = recurso(nombre);
        var config = esperar(admin.describeConfigs(List.of(recurso)).values().get(recurso));

        Map<String, String> visibles = new TreeMap<>();
        for (String clave : CONFIG_VISIBLE) {
            ConfigEntry entrada = config.get(clave);
            if (entrada != null) {
                visibles.put(clave, entrada.value());
            }
        }
        List<Dtos.Particion> particiones = descripcion.partitions().stream()
                .map(p -> new Dtos.Particion(p.partition(), p.leader() == null ? -1 : p.leader().id(),
                        ids(p.replicas()), ids(p.isr())))
                .toList();
        int replicas = particiones.isEmpty() ? 0 : particiones.get(0).replicas().size();
        return new Dtos.Topic(nombre, particiones.size(), replicas, visibles, particiones);
    }

    public void crear(Dtos.CrearTopic peticion) {
        NewTopic topic = new NewTopic(peticion.nombre(), peticion.particiones(), peticion.replicas());
        if (peticion.config() != null) {
            topic.configs(peticion.config());
        }
        esperar(admin.createTopics(List.of(topic)).all());
    }

    public void cambiarConfig(String nombre, Map<String, String> config) {
        Collection<AlterConfigOp> cambios = config.entrySet().stream()
                .map(e -> new AlterConfigOp(new ConfigEntry(e.getKey(), e.getValue()), AlterConfigOp.OpType.SET))
                .toList();
        esperar(admin.incrementalAlterConfigs(Map.of(recurso(nombre), cambios)).all());
    }

    /** Kafka solo permite AUMENTAR particiones. */
    public void aumentarParticiones(String nombre, int total) {
        esperar(admin.createPartitions(Map.of(nombre, NewPartitions.increaseTo(total))).all());
    }

    public void eliminar(String nombre) {
        validarNoInterno(nombre);
        esperar(admin.deleteTopics(List.of(nombre)).all());
    }

    public List<String> listarGrupos() {
        return esperar(admin.listConsumerGroups().all()).stream()
                .map(ConsumerGroupListing::groupId).sorted().toList();
    }

    public Dtos.Grupo describirGrupo(String id) {
        ConsumerGroupDescription grupo =
                esperar(admin.describeConsumerGroups(List.of(id)).describedGroups().get(id));
        Map<TopicPartition, OffsetAndMetadata> confirmados =
                esperar(admin.listConsumerGroupOffsets(id).partitionsToOffsetAndMetadata());
        if (confirmados.isEmpty() && grupo.members().isEmpty()) {
            throw new IllegalArgumentException("No existe el grupo " + id);
        }

        Map<TopicPartition, OffsetSpec> consulta = confirmados.keySet().stream()
                .collect(Collectors.toMap(tp -> tp, tp -> OffsetSpec.latest(), (a, b) -> a, LinkedHashMap::new));
        Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> finales =
                esperar(admin.listOffsets(consulta).all());

        List<Dtos.Posicion> posiciones = confirmados.entrySet().stream()
                .filter(e -> e.getValue() != null)
                .map(e -> {
                    long confirmado = e.getValue().offset();
                    long ultimo = finales.get(e.getKey()).offset();
                    return new Dtos.Posicion(e.getKey().topic(), e.getKey().partition(), confirmado, ultimo,
                            Math.max(0, ultimo - confirmado));
                })
                .sorted(Comparator.comparing(Dtos.Posicion::topic).thenComparingInt(Dtos.Posicion::particion))
                .toList();

        return new Dtos.Grupo(id, grupo.state().toString(), grupo.members().size(),
                posiciones.stream().mapToLong(Dtos.Posicion::lag).sum(), posiciones);
    }

    /** Solo funciona si el grupo no tiene consumidores conectados. */
    public void eliminarGrupo(String id) {
        esperar(admin.deleteConsumerGroups(List.of(id)).all());
    }

    private static void validarNoInterno(String nombre) {
        if (nombre.startsWith("_")) {
            throw new IllegalArgumentException("Los topics internos de Kafka no se pueden eliminar");
        }
    }

    private static ConfigResource recurso(String topic) {
        return new ConfigResource(ConfigResource.Type.TOPIC, topic);
    }

    private static List<Integer> ids(List<Node> nodos) {
        return nodos.stream().map(Node::id).toList();
    }

    /** Espera la respuesta del clúster y deja salir la excepción original de Kafka. */
    private static <T> T esperar(KafkaFuture<T> futuro) {
        try {
            return futuro.get(15, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Operación interrumpida", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException causa) {
                throw causa;
            }
            throw new IllegalStateException(e.getCause());
        } catch (TimeoutException e) {
            throw new org.apache.kafka.common.errors.TimeoutException("Kafka no respondió a tiempo");
        }
    }
}
